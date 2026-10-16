package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.strava.session.InvalidRequestDumpException;
import ddns.wadosm.footprint.strava.session.SessionService;
import ddns.wadosm.footprint.strava.session.StravaSession;
import ddns.wadosm.footprint.sync.SyncRunner;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Post;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Write-only: a pasted request goes in, only cookie names come back. There is no endpoint that returns cookie values.
 * Access control is nginx's (LAN, or basic auth from outside), like every app on minipc.
 */
@Controller("/api/session")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final SyncRunner syncRunner;

    @Post
    public HttpResponse<?> replace(@Body SessionPaste paste) {
        try {
            StravaSession session = sessionService.replace(paste.dump());
            syncRunner.sessionReplaced();
            return HttpResponse.ok(new SessionStored(session.cookies().names(), session.pastedAt()));
        } catch (InvalidRequestDumpException e) {
            return HttpResponse.badRequest(Problem.of(e.getMessage()));
        }
    }

    @Serdeable
    public record SessionPaste(String dump) {

        @Override
        public String toString() {
            return "SessionPaste[" + (dump == null ? 0 : dump.length()) + " chars]";
        }
    }

    @Serdeable
    public record SessionStored(List<String> cookieNames, Instant pastedAt) {
    }
}
