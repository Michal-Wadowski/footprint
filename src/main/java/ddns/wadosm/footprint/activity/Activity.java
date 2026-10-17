package ddns.wadosm.footprint.activity;

import ddns.wadosm.footprint.calories.Calories;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * @param sportType        Strava's sport type (Run, Walk, Ride, ...), the same for both sources
 * @param utcOffsetSeconds offset of the local time at the start
 * @param distanceMeters   measured on the corrected route, if there is one
 * @param movingSeconds    measured on the corrected route, if there is one
 * @param gpsCorrection    the recorded values, when the route was corrected
 * @param calories         computed by the app, never Strava's value
 */
@Serdeable
public record Activity(long id,
                       String name,
                       String description,
                       String sportType,
                       Instant startTime,
                       int utcOffsetSeconds,
                       double distanceMeters,
                       int movingSeconds,
                       int elapsedSeconds,
                       Optional<Double> elevationGainMeters,
                       boolean trainer,
                       boolean commute,
                       Optional<Integer> averageHeartRate,
                       Optional<Integer> maxHeartRate,
                       boolean hasRoute,
                       Optional<GpsCorrection> gpsCorrection,
                       ActivitySource source,
                       Optional<Calories> calories) {

    public LocalDate localDate() {
        return startTime.atOffset(ZoneOffset.ofTotalSeconds(utcOffsetSeconds)).toLocalDate();
    }

    /**
     * Average speed while moving, in m/s; zero for an activity without movement.
     */
    public double movingSpeed() {
        return movingSeconds > 0 ? distanceMeters / movingSeconds : 0;
    }

    public Activity withCalories(Calories computed) {
        return new Activity(id, name, description, sportType, startTime, utcOffsetSeconds, distanceMeters, movingSeconds, elapsedSeconds,
                elevationGainMeters, trainer, commute, averageHeartRate, maxHeartRate, hasRoute, gpsCorrection, source, Optional.of(computed));
    }
}
