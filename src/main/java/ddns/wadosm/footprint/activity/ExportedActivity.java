package ddns.wadosm.footprint.activity;

import java.time.Instant;
import java.util.Optional;

/**
 * A row of the export's activities.csv, already mapped to Strava's sport type and SI units.
 */
public record ExportedActivity(long id,
                               Instant startTime,
                               String name,
                               String sportType,
                               String description,
                               String fileName,
                               int elapsedSeconds,
                               int movingSeconds,
                               double distanceMeters,
                               Optional<Double> elevationGainMeters,
                               boolean commute,
                               Optional<Integer> averageHeartRate,
                               Optional<Integer> maxHeartRate) {
}
