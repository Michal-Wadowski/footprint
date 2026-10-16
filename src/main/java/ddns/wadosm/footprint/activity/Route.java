package ddns.wadosm.footprint.activity;

import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * Per-point series, column by column (compact in storage and for the map). Columns without data are empty.
 *
 * @param hidden true for points Strava hides from others (privacy zone, hidden start/end); always false for the export
 * @param time   seconds from the start
 */
@Serdeable
public record Route(long activityId,
                    List<Double> latitude,
                    List<Double> longitude,
                    List<Boolean> hidden,
                    List<Integer> time,
                    List<Double> distance,
                    List<Double> altitude,
                    List<Integer> heartRate,
                    List<Integer> cadence) {

    public boolean hasPositions() {
        return !latitude.isEmpty();
    }
}
