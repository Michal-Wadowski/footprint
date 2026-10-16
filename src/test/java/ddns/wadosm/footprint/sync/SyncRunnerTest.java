package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.calories.BodyProfile;
import ddns.wadosm.footprint.notify.ProblemNotifier;
import ddns.wadosm.footprint.settings.Settings;
import ddns.wadosm.footprint.settings.SettingsService;
import ddns.wadosm.footprint.store.InMemoryStateStore;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import ddns.wadosm.footprint.strava.http.StravaClient;
import ddns.wadosm.footprint.strava.http.StravaRun;
import ddns.wadosm.footprint.strava.session.Cookies;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import ddns.wadosm.footprint.strava.session.StravaSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyncRunnerTest {

    private static final Instant NOW = Instant.parse("2026-10-17T08:00:00Z");
    private static final int INTERVAL_MINUTES = 360;
    private static final int JITTER_MINUTES = 30;
    private static final long SHIFT_SECONDS = -600;
    private static final Settings SETTINGS = new Settings(BodyProfile.empty(), List.of(), INTERVAL_MINUTES, JITTER_MINUTES, false);
    private static final SyncResult RESULT = new SyncResult(1, 0, 0, 5);
    private static final StravaSession SESSION = new StravaSession(new Cookies(Map.of("_strava4_session", "secretsessionvalue")), "UA", "pl",
            NOW, Optional.empty());

    @Mock
    SyncService syncService;
    @Mock
    StravaClient stravaClient;
    @Mock
    StravaRun run;
    @Mock
    SessionStore sessionStore;
    @Mock
    SettingsService settingsService;
    @Mock
    ProblemNotifier notifier;
    @Mock
    RandomGenerator random;

    private final InMemoryStateStore stateStore = new InMemoryStateStore();
    private SyncRunner runner;

    @BeforeEach
    void setUp() {
        lenient().when(settingsService.get()).thenReturn(SETTINGS);
        lenient().when(sessionStore.load()).thenReturn(Optional.of(SESSION));
        lenient().when(stravaClient.openRun()).thenReturn(run);
        lenient().when(random.nextLong(anyLong(), anyLong())).thenReturn(SHIFT_SECONDS);
        runner = new SyncRunner(syncService, stravaClient, sessionStore, settingsService, stateStore, notifier, new Redactor(sessionStore),
                random, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void success_is_recorded_reported_as_recovery_and_the_next_run_is_scheduled_with_jitter() {
        when(syncService.sync(run)).thenReturn(RESULT);

        SyncRunner.RunOutcome outcome = runner.run(SyncTrigger.MANUAL);

        assertThat(outcome.result()).contains(RESULT);
        SyncState state = runner.status().state();
        assertThat(state.lastSuccessAt()).contains(NOW);
        assertThat(state.lastResult()).contains(RESULT);
        assertThat(state.nextRunAt()).contains(NOW.plus(Duration.ofMinutes(INTERVAL_MINUTES)).plusSeconds(SHIFT_SECONDS));
        verify(notifier).recovered();
    }

    @Test
    void expired_session_pauses_syncing_until_a_new_session_is_pasted() {
        when(syncService.sync(run)).thenThrow(new StravaException(ErrorCategory.SESSION_EXPIRED, "/athlete/training: Redirected to login"));

        runner.run(SyncTrigger.SCHEDULED);
        SyncRunner.RunOutcome next = runner.run(SyncTrigger.SCHEDULED);

        assertThat(next.message()).hasValueSatisfying(message -> assertThat(message).contains("wygasła"));
        verify(stravaClient, times(1)).openRun();
        verify(notifier).problem(ErrorCategory.SESSION_EXPIRED, "/athlete/training: Redirected to login");

        runner.sessionReplaced();
        doReturn(RESULT).when(syncService).sync(run);
        assertThat(runner.run(SyncTrigger.SCHEDULED).result()).contains(RESULT);
    }

    @Test
    void possible_challenge_blocks_until_confirmed_by_hand() {
        when(syncService.sync(run)).thenThrow(new StravaException(ErrorCategory.CHALLENGED, "/athlete/training: Strava answered 403"));

        runner.run(SyncTrigger.SCHEDULED);

        assertThat(runner.status().state().block()).hasValueSatisfying(block -> assertThat(block.reason()).contains("403"));
        assertThat(runner.run(SyncTrigger.MANUAL).result()).isEmpty();
        assertThat(runner.startManual().started()).isFalse();
        verify(stravaClient, times(1)).openRun();

        runner.confirmUnblock();
        doReturn(RESULT).when(syncService).sync(run);
        assertThat(runner.run(SyncTrigger.MANUAL).result()).contains(RESULT);
    }

    @Test
    void network_errors_are_notified_only_once_they_repeat() {
        when(syncService.sync(run)).thenThrow(new StravaException(ErrorCategory.NETWORK, "timeout"));

        runner.run(SyncTrigger.SCHEDULED);
        runner.run(SyncTrigger.SCHEDULED);
        verify(notifier, never()).problem(eq(ErrorCategory.NETWORK), anyString());

        runner.run(SyncTrigger.SCHEDULED);
        verify(notifier).problem(ErrorCategory.NETWORK, "timeout");
        assertThat(runner.status().state().consecutiveNetworkFailures()).isEqualTo(SyncRunner.NETWORK_FAILURES_BEFORE_NOTIFYING);
    }

    @Test
    void unexpected_exception_is_categorised_and_redacted() {
        when(syncService.sync(run)).thenThrow(new IllegalStateException("broken near secretsessionvalue"));

        SyncRunner.RunOutcome outcome = runner.run(SyncTrigger.MANUAL);

        assertThat(outcome.error()).contains(ErrorCategory.UNEXPECTED);
        assertThat(outcome.message()).hasValue("IllegalStateException: broken near <redacted>");
    }

    @Test
    void kill_switch_means_no_run_is_even_opened() {
        when(settingsService.get()).thenReturn(SETTINGS.withKillSwitch(true));

        assertThat(runner.run(SyncTrigger.SCHEDULED).message()).contains("Wyłącznik awaryjny jest włączony");
        assertThat(runner.startManual().started()).isFalse();
        verify(stravaClient, never()).openRun();
    }

    @Test
    void scheduled_tick_only_plans_the_first_run_and_runs_once_due() {
        runner.runScheduledIfDue();

        verify(stravaClient, never()).openRun();
        assertThat(runner.status().state().nextRunAt()).isPresent();

        stateStore.put(SyncStateStore.KEY, SyncState.initial().scheduledAt(NOW.minusSeconds(1)));
        when(syncService.sync(run)).thenReturn(RESULT);
        runner.runScheduledIfDue();
        verify(syncService).sync(run);
    }
}
