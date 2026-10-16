package ddns.wadosm.footprint.strava.parse;

import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;
import java.util.Optional;

/**
 * One row of "My Activities" (docs/research.md §2): every summary value the app uses comes from here.
 *
 * @param utcOffsetSeconds offset of the activity's local time, from {@code start_date_local_raw}
 */
@Serdeable
public record ListedActivity(long id,
                             String name,
                             String description,
                             String sportType,
                             Instant startTime,
                             int utcOffsetSeconds,
                             double distanceMeters,
                             int movingSeconds,
                             int elapsedSeconds,
                             Optional<Double> elevationGainMeters,
                             boolean hasLatlng,
                             boolean trainer,
                             boolean commute,
                             boolean privateActivity,
                             String visibility) {
}
