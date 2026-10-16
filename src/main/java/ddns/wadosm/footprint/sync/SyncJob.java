package ddns.wadosm.footprint.sync;

import io.micronaut.context.annotation.Requires;
import io.micronaut.scheduling.annotation.Scheduled;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

/**
 * Checks every tick whether a scheduled sync is due; interval and jitter are settings, so they can change at run time.
 * Enabled per environment ("footprint.sync.enabled"), so tests and plain context startups never reach Strava.
 */
@Singleton
@RequiredArgsConstructor
@Requires(property = "footprint.sync.enabled", value = "true")
public class SyncJob {

    private final SyncRunner runner;

    @Scheduled(initialDelay = "${footprint.sync.initial-delay}", fixedDelay = "${footprint.sync.tick}")
    void tick() {
        runner.runScheduledIfDue();
    }
}
