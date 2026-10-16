package ddns.wadosm.footprint.strava.parse;

import java.util.List;

/**
 * Per-point series of an activity. Series Strava has no data for are empty lists (the response omits them).
 *
 * @param hidden true where the point is inside a privacy zone or the hidden start/end ({@code privacy} value 2)
 */
public record ActivityStreams(List<Double> latitude,
                              List<Double> longitude,
                              List<Boolean> hidden,
                              List<Integer> time,
                              List<Double> distance,
                              List<Double> altitude,
                              List<Integer> heartRate,
                              List<Integer> cadence) {
}
