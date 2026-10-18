package ddns.wadosm.footprint.activity;

import io.micronaut.serde.annotation.Serdeable;

/**
 * A stretch of the corrected route where the athlete stood (or crawled slower than the sport's auto-pause speed).
 *
 * @param startSeconds seconds from the activity's start, as in {@link Route#time()}
 * @param seconds      how long the stop lasted
 */
@Serdeable
public record RouteStop(int startSeconds, int seconds, double latitude, double longitude) {
}
