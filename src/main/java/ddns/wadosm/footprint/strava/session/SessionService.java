package ddns.wadosm.footprint.strava.session;

import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.util.Optional;

/**
 * Stores a session pasted on the Session page. Write-only: nothing reads cookie values back out of the app.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
public class SessionService {

    private final RequestDumpParser parser;
    private final SessionStore sessionStore;
    private final Clock clock;

    /**
     * @return names of the stored cookies
     * @throws InvalidRequestDumpException when the paste is not a usable logged-in Strava request
     */
    public StravaSession replace(String dump) {
        PastedRequest pasted = parser.parse(dump);
        StravaSession session = new StravaSession(pasted.cookies(), pasted.userAgent(), pasted.acceptLanguage(), clock.instant(),
                Optional.empty());
        sessionStore.save(session);
        log.info("New Strava session stored with cookies {}", pasted.cookies().names());
        return session;
    }
}
