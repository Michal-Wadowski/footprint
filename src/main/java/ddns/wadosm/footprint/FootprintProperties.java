package ddns.wadosm.footprint;

import io.micronaut.context.annotation.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;

/**
 * Static configuration. Settings changed in the app (sync interval, kill switch, body parameters) live in the database.
 *
 * @param athleteId the only Strava athlete whose pages are accepted
 * @param appUrl    public address of the app, used for links in notifications
 * @param zone      time zone of activities imported from the export, which carries no UTC offset
 */
@ConfigurationProperties("footprint")
public record FootprintProperties(long athleteId,
                                  String sessionFile,
                                  String importDir,
                                  String appUrl,
                                  ZoneId zone,
                                  Throttle throttle) {

    /**
     * Request footprint of one sync run, see docs/research.md §10.1.
     */
    @ConfigurationProperties("throttle")
    public record Throttle(Duration minDelay,
                           Duration maxDelay,
                           int maxRequestsPerRun,
                           int maxListPages,
                           int maxNewActivitiesPerRun,
                           int maxServerErrorAttempts,
                           Duration serverErrorBackoff,
                           Duration rateLimitBackoff) {
    }
}
