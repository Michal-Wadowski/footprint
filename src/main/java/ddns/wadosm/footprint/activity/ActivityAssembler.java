package ddns.wadosm.footprint.activity;

import ddns.wadosm.footprint.strava.parse.ActivityStreams;
import ddns.wadosm.footprint.strava.parse.ListedActivity;

import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Builds the same model from both sources (docs/research.md §8): summary values from "My Activities" or the export
 * CSV, the route and heart rate from the streams or the GPX. The route is corrected ({@link CorrectedRoute}) and the
 * distance and moving time measured on it. Calories are added later, from the settings.
 */
public final class ActivityAssembler {

    private ActivityAssembler() {
    }

    public static Assembled fromStrava(ListedActivity listed, Optional<ActivityStreams> streams) {
        Optional<CorrectedRoute> corrected = streams.map(series -> CorrectedRoute.of(new Route(listed.id(), series.latitude(),
                series.longitude(), series.hidden(), series.time(), series.distance(), series.altitude(), series.heartRate(), series.cadence()),
                listed.sportType(), listed.distanceMeters(), listed.movingSeconds()));
        Optional<Route> route = corrected.map(CorrectedRoute::route);
        Activity activity = new Activity(listed.id(), listed.name(), listed.description(), listed.sportType(), listed.startTime(),
                listed.utcOffsetSeconds(), corrected.map(CorrectedRoute::distanceMeters).orElse(listed.distanceMeters()),
                corrected.map(CorrectedRoute::movingSeconds).orElse(listed.movingSeconds()), listed.elapsedSeconds(),
                listed.elevationGainMeters(), listed.trainer(), listed.commute(),
                route.flatMap(series -> HeartRateStats.average(series.heartRate(), series.time())),
                route.flatMap(series -> HeartRateStats.max(series.heartRate())),
                route.filter(Route::hasPositions).isPresent(), corrected.flatMap(CorrectedRoute::correction), ActivitySource.STRAVA,
                Optional.empty());
        return new Assembled(activity, route);
    }

    /**
     * Values listed by "My Activities" replace the stored ones; route, heart rate and calories are kept. Distance and moving
     * time measured on a corrected route are kept too; the listed ones become the recorded values.
     */
    public static Activity withListedValues(Activity stored, ListedActivity listed) {
        Optional<GpsCorrection> correction = stored.gpsCorrection()
                .map(previous -> previous.withRecorded(listed.distanceMeters(), listed.movingSeconds()));
        return new Activity(stored.id(), listed.name(), listed.description(), listed.sportType(), listed.startTime(),
                listed.utcOffsetSeconds(), correction.isPresent() ? stored.distanceMeters() : listed.distanceMeters(),
                correction.isPresent() ? stored.movingSeconds() : listed.movingSeconds(), listed.elapsedSeconds(),
                listed.elevationGainMeters(), listed.trainer(), listed.commute(), stored.averageHeartRate(), stored.maxHeartRate(),
                stored.hasRoute(), correction, stored.source(), stored.calories());
    }

    public static boolean listedValuesDiffer(Activity stored, ListedActivity listed) {
        return !withListedValues(stored, listed).equals(stored);
    }

    /**
     * The track itself changed on Strava (cropped, trimmed): the stored route and the values measured on it are stale.
     * Compared with the recorded values, as the stored distance and moving time may be measured on the corrected route.
     */
    public static boolean trackDiffers(Activity stored, ListedActivity listed) {
        double recordedMeters = stored.gpsCorrection().map(GpsCorrection::recordedMeters).orElse(stored.distanceMeters());
        int recordedMovingSeconds = stored.gpsCorrection().map(GpsCorrection::recordedMovingSeconds).orElse(stored.movingSeconds());
        return !stored.startTime().equals(listed.startTime()) || recordedMeters != listed.distanceMeters()
                || recordedMovingSeconds != listed.movingSeconds() || stored.elapsedSeconds() != listed.elapsedSeconds();
    }

    public static Assembled fromExport(ExportedActivity exported, Optional<GpxTrack> track, ZoneId zone) {
        Optional<CorrectedRoute> corrected = track.filter(points -> !points.latitude().isEmpty())
                .map(points -> CorrectedRoute.of(route(exported.id(), points), exported.sportType(), exported.distanceMeters(),
                        exported.movingSeconds()));
        Optional<Route> route = corrected.map(CorrectedRoute::route);
        int offset = zone.getRules().getOffset(exported.startTime()).getTotalSeconds();
        Optional<Integer> averageHeartRate = exported.averageHeartRate()
                .or(() -> route.flatMap(series -> HeartRateStats.average(series.heartRate(), series.time())));
        Optional<Integer> maxHeartRate = exported.maxHeartRate().or(() -> route.flatMap(series -> HeartRateStats.max(series.heartRate())));
        Activity activity = new Activity(exported.id(), exported.name(), exported.description(), exported.sportType(), exported.startTime(),
                offset, corrected.map(CorrectedRoute::distanceMeters).orElse(exported.distanceMeters()),
                corrected.map(CorrectedRoute::movingSeconds).orElse(exported.movingSeconds()), exported.elapsedSeconds(),
                exported.elevationGainMeters(), false, exported.commute(), averageHeartRate, maxHeartRate, route.isPresent(),
                corrected.flatMap(CorrectedRoute::correction), ActivitySource.EXPORT, Optional.empty());
        return new Assembled(activity, route);
    }

    // The GPX has no privacy flags and no distance; distance is summed point to point
    private static Route route(long activityId, GpxTrack track) {
        int points = track.latitude().size();
        List<Integer> time = new ArrayList<>(points);
        List<Double> distance = new ArrayList<>(points);
        double total = 0;
        for (int index = 0; index < points; index++) {
            if (index > 0) {
                total += Haversine.meters(track.latitude().get(index - 1), track.longitude().get(index - 1),
                        track.latitude().get(index), track.longitude().get(index));
            }
            distance.add(total);
            time.add(track.time().isEmpty() ? index : (int) Duration.between(track.time().getFirst(), track.time().get(index)).toSeconds());
        }
        return new Route(activityId, track.latitude(), track.longitude(), Collections.nCopies(points, false), time, distance,
                track.elevation(), track.heartRate(), track.cadence());
    }

    public record Assembled(Activity activity, Optional<Route> route) {
    }
}
