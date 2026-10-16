package ddns.wadosm.footprint.background;

import io.micronaut.serde.annotation.Serdeable;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * A long task started from the app (import, reparse) that runs in the background, one at a time, with progress and
 * the outcome of the last run for the status page.
 */
@Slf4j
public final class BackgroundJob<T> {

    private final String name;
    private final Clock clock;
    private final ExecutorService executor;
    private final AtomicReference<String> running = new AtomicReference<>();
    private final AtomicInteger done = new AtomicInteger();
    private final AtomicInteger total = new AtomicInteger();
    private final AtomicReference<Outcome<T>> last = new AtomicReference<>();

    public BackgroundJob(String name, Clock clock) {
        this.name = name;
        this.clock = clock;
        this.executor = Executors.newSingleThreadExecutor(Thread.ofVirtual().name(name).factory());
    }

    /**
     * @return false when this job is already running
     */
    public boolean start(String label, Function<Progress, T> work) {
        if (!running.compareAndSet(null, label)) {
            return false;
        }
        done.set(0);
        total.set(0);
        executor.submit(() -> {
            try {
                T result = work.apply(new Progress(done, total));
                last.set(new Outcome<>(label, clock.instant(), Optional.of(result), Optional.empty()));
            } catch (RuntimeException e) {
                log.error("{} of {} failed", name, label, e);
                last.set(new Outcome<>(label, clock.instant(), Optional.empty(), Optional.ofNullable(e.getMessage())));
            } finally {
                running.set(null);
            }
        });
        return true;
    }

    public Status<T> status() {
        return new Status<>(Optional.ofNullable(running.get()), done.get(), total.get(), Optional.ofNullable(last.get()));
    }

    public record Progress(AtomicInteger done, AtomicInteger total) {

        public void total(int value) {
            total.set(value);
        }

        public void done(int value) {
            done.set(value);
        }
    }

    @Serdeable
    public record Status<T>(Optional<String> running, int done, int total, Optional<Outcome<T>> last) {
    }

    @Serdeable
    public record Outcome<T>(String label, Instant at, Optional<T> result, Optional<String> error) {
    }
}
