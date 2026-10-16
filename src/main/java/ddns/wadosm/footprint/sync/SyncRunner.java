package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.notify.ProblemNotifier;
import ddns.wadosm.footprint.settings.Settings;
import ddns.wadosm.footprint.settings.SettingsService;
import ddns.wadosm.footprint.store.StateStore;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import ddns.wadosm.footprint.strava.http.OutboundRefusedException;
import ddns.wadosm.footprint.strava.http.StravaClient;
import ddns.wadosm.footprint.strava.http.StravaRun;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.random.RandomGenerator;

/**
 * Runs syncs one at a time for both the schedule and "Sync now", and turns failures into state: an expired session
 * pauses syncing until a new one is pasted, a possible challenge blocks every request until confirmed in the app,
 * network errors are only reported once they repeat. A second request while a sync runs is refused, not queued.
 */
@Slf4j
@Singleton
public class SyncRunner {

    static final int NETWORK_FAILURES_BEFORE_NOTIFYING = 3;
    private static final long MINUTE_SECONDS = 60;

    private final SyncService syncService;
    private final StravaClient stravaClient;
    private final SessionStore sessionStore;
    private final SettingsService settingsService;
    private final StateStore stateStore;
    private final ProblemNotifier notifier;
    private final Redactor redactor;
    private final RandomGenerator random;
    private final Clock clock;
    private final ReentrantLock lock = new ReentrantLock();
    private final AtomicReference<Running> running = new AtomicReference<>();
    private final ExecutorService manualRuns = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("manual-sync").factory());

    public SyncRunner(SyncService syncService, StravaClient stravaClient, SessionStore sessionStore, SettingsService settingsService,
                      StateStore stateStore, ProblemNotifier notifier, Redactor redactor, RandomGenerator random, Clock clock) {
        this.syncService = syncService;
        this.stravaClient = stravaClient;
        this.sessionStore = sessionStore;
        this.settingsService = settingsService;
        this.stateStore = stateStore;
        this.notifier = notifier;
        this.redactor = redactor;
        this.random = random;
        this.clock = clock;
    }

    /**
     * Called by the job every few minutes; runs when the stored next run time has come.
     */
    public void runScheduledIfDue() {
        SyncState state = state();
        Instant now = clock.instant();
        if (state.nextRunAt().isEmpty()) {
            schedule(state, now);
            return;
        }
        if (!now.isBefore(state.nextRunAt().get())) {
            run(SyncTrigger.SCHEDULED);
        }
    }

    /**
     * Starts a sync in the background ("Sync now"); the outcome shows in {@link #status()}.
     */
    public StartOutcome startManual() {
        Optional<String> refusal = refusal();
        if (refusal.isPresent()) {
            return new StartOutcome(false, refusal);
        }
        if (running.get() != null) {
            return new StartOutcome(false, Optional.of("Synchronizacja już trwa"));
        }
        manualRuns.submit(() -> run(SyncTrigger.MANUAL));
        return new StartOutcome(true, Optional.empty());
    }

    public RunOutcome run(SyncTrigger trigger) {
        if (!lock.tryLock()) {
            return RunOutcome.skipped("Synchronizacja już trwa");
        }
        try {
            Optional<String> refusal = refusal();
            if (refusal.isPresent()) {
                log.info("{} sync skipped: {}", trigger, refusal.get());
                return RunOutcome.skipped(refusal.get());
            }
            running.set(new Running(trigger, clock.instant()));
            return execute();
        } finally {
            running.set(null);
            schedule(state(), clock.instant());
            lock.unlock();
        }
    }

    public SyncStatus status() {
        SyncState state = state();
        Settings settings = settingsService.get();
        return new SyncStatus(Optional.ofNullable(running.get()), state, settings.killSwitch(),
                sessionStore.load().map(session -> new SessionInfo(session.pastedAt(), session.lastAcceptedAt(), session.cookies().names())));
    }

    /**
     * Confirms by hand that syncing may continue after a possible challenge.
     */
    public void confirmUnblock() {
        save(state().unblocked());
        log.info("Block lifted by hand");
    }

    public void sessionReplaced() {
        save(state().withNewSession());
    }

    /**
     * Recomputes the next run after the interval or jitter changed.
     */
    public void reschedule() {
        schedule(state().withoutNextRun(), clock.instant());
    }

    private RunOutcome execute() {
        Instant startedAt = clock.instant();
        try {
            StravaRun run = stravaClient.openRun();
            SyncResult result = syncService.sync(run);
            save(state().succeeded(clock.instant(), result));
            notifier.recovered();
            return RunOutcome.done(result);
        } catch (OutboundRefusedException e) {
            log.info("Sync stopped: {}", e.getMessage());
            return RunOutcome.skipped(e.getMessage());
        } catch (StravaException e) {
            return failed(startedAt, e.getCategory(), redactor.redact(e.getMessage()), e);
        } catch (RuntimeException e) {
            return failed(startedAt, ErrorCategory.UNEXPECTED, redactor.redact(e.getClass().getSimpleName() + ": " + e.getMessage()), e);
        }
    }

    private RunOutcome failed(Instant at, ErrorCategory category, String message, RuntimeException cause) {
        log.warn("Sync failed ({}): {}", category, message, category == ErrorCategory.UNEXPECTED ? cause : null);
        SyncState previous = state();
        int networkFailures = category == ErrorCategory.NETWORK ? previous.consecutiveNetworkFailures() + 1 : 0;
        Optional<Block> block = category.blocksUntilConfirmed() ? Optional.of(new Block(message, at)) : previous.block();
        save(previous.failed(at, new SyncError(category, message, at), category.needsNewSession(), block, networkFailures));
        if (category != ErrorCategory.NETWORK || networkFailures >= NETWORK_FAILURES_BEFORE_NOTIFYING) {
            notifier.problem(category, message);
        }
        return RunOutcome.failed(category, message);
    }

    private Optional<String> refusal() {
        SyncState state = state();
        if (settingsService.get().killSwitch()) {
            return Optional.of("Wyłącznik awaryjny jest włączony");
        }
        if (state.block().isPresent()) {
            return Optional.of("Wstrzymane do potwierdzenia po: " + state.block().get().reason());
        }
        if (sessionStore.load().isEmpty()) {
            return Optional.of("Brak sesji Strava — wklej ją na stronie Sesja");
        }
        if (state.sessionExpired()) {
            return Optional.of("Sesja Strava wygasła — wklej nową na stronie Sesja");
        }
        return Optional.empty();
    }

    // Next run: interval after the last run (or now), shifted by a random jitter, never in the past
    private void schedule(SyncState state, Instant now) {
        Settings settings = settingsService.get();
        long jitterSeconds = settings.syncJitterMinutes() * MINUTE_SECONDS;
        long shift = jitterSeconds > 0 ? random.nextLong(-jitterSeconds, jitterSeconds + 1) : 0;
        Instant planned = state.lastRunAt().orElse(now).plus(Duration.ofMinutes(settings.syncIntervalMinutes())).plusSeconds(shift);
        Instant next = planned.isBefore(now) ? now.plusSeconds(jitterSeconds > 0 ? random.nextLong(0, jitterSeconds + 1) : 0) : planned;
        save(state.scheduledAt(next));
    }

    private SyncState state() {
        return SyncStateStore.load(stateStore);
    }

    private void save(SyncState state) {
        SyncStateStore.save(stateStore, state);
    }

    @Serdeable
    public record Running(SyncTrigger trigger, Instant since) {
    }

    @Serdeable
    public record SessionInfo(Instant pastedAt, Optional<Instant> lastAcceptedAt, List<String> cookieNames) {
    }

    @Serdeable
    public record SyncStatus(Optional<Running> running, SyncState state, boolean killSwitch, Optional<SessionInfo> session) {
    }

    @Serdeable
    public record StartOutcome(boolean started, Optional<String> reason) {
    }

    @Serdeable
    public record RunOutcome(Optional<SyncResult> result, Optional<ErrorCategory> error, Optional<String> message) {

        static RunOutcome done(SyncResult result) {
            return new RunOutcome(Optional.of(result), Optional.empty(), Optional.empty());
        }

        static RunOutcome failed(ErrorCategory category, String message) {
            return new RunOutcome(Optional.empty(), Optional.of(category), Optional.of(message));
        }

        static RunOutcome skipped(String reason) {
            return new RunOutcome(Optional.empty(), Optional.empty(), Optional.of(reason));
        }
    }
}
