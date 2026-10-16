package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.store.MongoFailedResponses;
import ddns.wadosm.footprint.store.MongoFailedResponses.FailedResponse;
import ddns.wadosm.footprint.sync.SyncRunner;
import ddns.wadosm.footprint.sync.SyncRunner.SyncStatus;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.MediaType;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Produces;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * Status bar and Status page: session, sync state, kill switch, recent rejected or unparseable responses.
 */
@Controller("/api/status")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class StatusController {

    static final int RECENT_FAILED_RESPONSES = 10;

    private final SyncRunner syncRunner;
    private final MongoFailedResponses failedResponses;

    @Get
    public StatusView status() {
        return new StatusView(syncRunner.status(), failedResponses.recent(RECENT_FAILED_RESPONSES));
    }

    /**
     * A kept (redacted) response, as text, for fixing a parser.
     */
    @Get("/failed-responses/{id}")
    @Produces(MediaType.TEXT_PLAIN)
    public HttpResponse<String> failedResponse(String id) {
        return failedResponses.body(id).map(HttpResponse::ok).orElseGet(HttpResponse::notFound);
    }

    @Serdeable
    public record StatusView(SyncStatus sync, List<FailedResponse> failedResponses) {
    }
}
