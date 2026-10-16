package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.sync.SyncRunner;
import ddns.wadosm.footprint.sync.SyncRunner.StartOutcome;
import ddns.wadosm.footprint.sync.SyncRunner.SyncStatus;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import lombok.RequiredArgsConstructor;

@Controller("/api/sync")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class SyncController {

    private final SyncRunner runner;

    /**
     * "Sync now": starts in the background, progress shows in {@link #status()}.
     */
    @Post
    public StartOutcome start() {
        return runner.startManual();
    }

    @Get
    public SyncStatus status() {
        return runner.status();
    }

    /**
     * Confirms that syncing may resume after a possible challenge.
     */
    @Post("/unblock")
    public SyncStatus unblock() {
        runner.confirmUnblock();
        return runner.status();
    }
}
