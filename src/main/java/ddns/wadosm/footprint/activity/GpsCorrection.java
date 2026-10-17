package ddns.wadosm.footprint.activity;

import io.micronaut.serde.annotation.Serdeable;

/**
 * The route was cleaned by {@link GpsFilter} and rebuilt by {@link GpsSmoothing}; the activity's distance and moving
 * time are measured on the result. These are the values from before.
 *
 * @param removedPoints         GPS errors dropped from the route
 * @param recordedMeters        distance as recorded (Strava's)
 * @param recordedMovingSeconds moving time as recorded (Strava's)
 */
@Serdeable
public record GpsCorrection(int removedPoints, double recordedMeters, int recordedMovingSeconds) {
}
