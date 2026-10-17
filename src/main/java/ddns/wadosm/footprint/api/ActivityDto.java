package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivitySource;
import ddns.wadosm.footprint.activity.GpsCorrection;
import ddns.wadosm.footprint.calories.Calories;
import io.micronaut.serde.annotation.Serdeable;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * @param localStart wall-clock time of the start where the activity took place
 */
@Serdeable
public record ActivityDto(long id,
                          String name,
                          String description,
                          String sportType,
                          LocalDateTime localStart,
                          double distanceMeters,
                          int movingSeconds,
                          int elapsedSeconds,
                          Optional<Double> elevationGainMeters,
                          double movingSpeed,
                          boolean trainer,
                          boolean commute,
                          Optional<Integer> averageHeartRate,
                          Optional<Integer> maxHeartRate,
                          boolean hasRoute,
                          Optional<GpsCorrection> gpsCorrection,
                          ActivitySource source,
                          Optional<Calories> calories,
                          String stravaUrl) {

    private static final String STRAVA_ACTIVITY = "https://www.strava.com/activities/";

    static ActivityDto of(Activity activity) {
        return new ActivityDto(activity.id(), activity.name(), activity.description(), activity.sportType(),
                activity.startTime().atOffset(ZoneOffset.ofTotalSeconds(activity.utcOffsetSeconds())).toLocalDateTime(),
                activity.distanceMeters(), activity.movingSeconds(), activity.elapsedSeconds(), activity.elevationGainMeters(),
                activity.movingSpeed(), activity.trainer(), activity.commute(), activity.averageHeartRate(), activity.maxHeartRate(),
                activity.hasRoute(), activity.gpsCorrection(), activity.source(), activity.calories(), STRAVA_ACTIVITY + activity.id());
    }
}
