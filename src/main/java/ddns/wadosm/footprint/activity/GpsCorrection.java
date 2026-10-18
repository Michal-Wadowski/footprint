package ddns.wadosm.footprint.activity;

import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * The route was cleaned by {@link GpsFilter} and rebuilt by {@link GpsSmoothing}; the activity's distance and moving
 * time are measured on the result. These are the values from before, and the stops found on the way.
 *
 * @param removedPoints         GPS errors dropped from the route
 * @param recordedMeters        distance as recorded (Strava's)
 * @param recordedMovingSeconds moving time as recorded (Strava's)
 * @param stops                 stops of {@link GpsSmoothing#MIN_STOP_SECONDS} or longer
 */
@Serdeable
public record GpsCorrection(int removedPoints, double recordedMeters, int recordedMovingSeconds, List<RouteStop> stops) {

    public GpsCorrection {
        // Corrections stored before stops were found have none
        stops = stops == null ? List.of() : List.copyOf(stops);
    }

    public GpsCorrection withRecorded(double meters, int movingSeconds) {
        return new GpsCorrection(removedPoints, meters, movingSeconds, stops);
    }
}
