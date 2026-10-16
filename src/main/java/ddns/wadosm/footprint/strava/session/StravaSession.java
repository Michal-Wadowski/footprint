package ddns.wadosm.footprint.strava.session;

import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;
import java.util.Optional;

/**
 * Browser session pasted on the Session page. Headers are replayed as the browser sent them, so requests look like
 * that browser's.
 *
 * @param lastAcceptedAt when Strava last accepted it, which over time shows how long a session lives
 */
@Serdeable
public record StravaSession(Cookies cookies,
                            String userAgent,
                            String acceptLanguage,
                            Instant pastedAt,
                            Optional<Instant> lastAcceptedAt) {

    public StravaSession withCookies(Cookies updated) {
        return new StravaSession(updated, userAgent, acceptLanguage, pastedAt, lastAcceptedAt);
    }

    public StravaSession acceptedAt(Instant at) {
        return new StravaSession(cookies, userAgent, acceptLanguage, pastedAt, Optional.of(at));
    }

    @Override
    public String toString() {
        return "StravaSession[" + cookies + ", pastedAt=" + pastedAt + "]";
    }
}
