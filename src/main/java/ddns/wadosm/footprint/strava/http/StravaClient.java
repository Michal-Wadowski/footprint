package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.time.Clock;
import java.util.random.RandomGenerator;

/**
 * The only way to Strava: every request goes through a {@link StravaRun}, which applies the throttle, the request cap
 * and the outbound policy (kill switch, block after a challenge).
 */
@Singleton
@RequiredArgsConstructor
public class StravaClient {

    private final StravaHttp http;
    private final SessionStore sessionStore;
    private final OutboundPolicy policy;
    private final FailedResponseSink failedResponses;
    private final Redactor redactor;
    private final Sleeper sleeper;
    private final RandomGenerator random;
    private final Clock clock;
    private final FootprintProperties properties;

    public StravaRun openRun() {
        policy.refusal().ifPresent(reason -> {
            throw new OutboundRefusedException(reason);
        });
        var session = sessionStore.load()
                .orElseThrow(() -> new StravaException(ErrorCategory.SESSION_EXPIRED, "No Strava session pasted yet"));
        return new StravaRun(http, sessionStore, policy, failedResponses, redactor, sleeper, random, clock, properties.throttle(), session);
    }
}
