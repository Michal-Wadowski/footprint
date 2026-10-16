package ddns.wadosm.footprint.activity;

import java.time.Instant;
import java.util.List;

/**
 * Track points of an export GPX; series without data (heart rate, cadence) are empty.
 */
public record GpxTrack(List<Double> latitude,
                       List<Double> longitude,
                       List<Double> elevation,
                       List<Instant> time,
                       List<Integer> heartRate,
                       List<Integer> cadence) {
}
