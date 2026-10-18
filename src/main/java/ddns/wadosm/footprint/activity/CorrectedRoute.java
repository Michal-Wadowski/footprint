package ddns.wadosm.footprint.activity;

import java.util.Optional;

/**
 * A recorded route with its GPS errors removed and smoothed, with the distance and moving time measured on it. The
 * correction only ever shortens: a longer result means the recording has gaps Strava knows better about. Without enough
 * points or times to work with, the recorded values stay.
 */
record CorrectedRoute(Route route, double distanceMeters, int movingSeconds, Optional<GpsCorrection> correction) {

    static CorrectedRoute of(Route recorded, String sportType, double recordedMeters, int recordedMovingSeconds) {
        double movingSpeed = recordedMovingSeconds > 0 ? recordedMeters / recordedMovingSeconds : 0;
        GpsFilter.Filtered filtered = GpsFilter.filter(recorded, sportType, movingSpeed);
        return GpsSmoothing.smooth(filtered.route(), sportType, movingSpeed)
                .map(smoothed -> new CorrectedRoute(smoothed.route(), Math.min(recordedMeters, smoothed.meters()),
                        Math.min(recordedMovingSeconds, smoothed.movingSeconds()),
                        Optional.of(new GpsCorrection(filtered.removedPoints(), recordedMeters, recordedMovingSeconds,
                                smoothed.stops()))))
                .orElseGet(() -> new CorrectedRoute(filtered.route(), recordedMeters, recordedMovingSeconds, Optional.empty()));
    }
}
