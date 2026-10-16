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
 * CSV, the route and heart rate from the streams or the GPX. Calories are added later, from the settings.
 */
public final class ActivityAssembler {

    private ActivityAssembler() {
    }

    public static Assembled fromStrava(ListedActivity listed, Optional<ActivityStreams> streams) {
        Optional<Route> route = streams.map(series -> new Route(listed.id(), series.latitude(), series.longitude(), series.hidden(),
                series.time(), series.distance(), series.altitude(), series.heartRate(), series.cadence()));
        Activity activity = new Activity(listed.id(), listed.name(), listed.description(), listed.sportType(), listed.startTime(),
                listed.utcOffsetSeconds(), listed.distanceMeters(), listed.movingSeconds(), listed.elapsedSeconds(),
                listed.elevationGainMeters(), listed.trainer(), listed.commute(),
                route.flatMap(series -> HeartRateStats.average(series.heartRate(), series.time())),
                route.flatMap(series -> HeartRateStats.max(series.heartRate())),
                route.filter(Route::hasPositions).isPresent(), ActivitySource.STRAVA, Optional.empty());
        return new Assembled(activity, route);
    }

    /**
     * Values listed by "My Activities" replace the stored ones; route, heart rate and calories are kept.
     */
    public static Activity withListedValues(Activity stored, ListedActivity listed) {
        return new Activity(stored.id(), listed.name(), listed.description(), listed.sportType(), listed.startTime(),
                listed.utcOffsetSeconds(), listed.distanceMeters(), listed.movingSeconds(), listed.elapsedSeconds(),
                listed.elevationGainMeters(), listed.trainer(), listed.commute(), stored.averageHeartRate(), stored.maxHeartRate(),
                stored.hasRoute(), stored.source(), stored.calories());
    }

    public static boolean listedValuesDiffer(Activity stored, ListedActivity listed) {
        return !withListedValues(stored, listed).equals(stored);
    }

    public static Assembled fromExport(ExportedActivity exported, Optional<GpxTrack> track, ZoneId zone) {
        Optional<Route> route = track.filter(points -> !points.latitude().isEmpty()).map(points -> route(exported.id(), points));
        int offset = zone.getRules().getOffset(exported.startTime()).getTotalSeconds();
        Optional<Integer> averageHeartRate = exported.averageHeartRate()
                .or(() -> route.flatMap(series -> HeartRateStats.average(series.heartRate(), series.time())));
        Optional<Integer> maxHeartRate = exported.maxHeartRate().or(() -> route.flatMap(series -> HeartRateStats.max(series.heartRate())));
        Activity activity = new Activity(exported.id(), exported.name(), exported.description(), exported.sportType(), exported.startTime(),
                offset, exported.distanceMeters(), exported.movingSeconds(), exported.elapsedSeconds(), exported.elevationGainMeters(),
                false, exported.commute(), averageHeartRate, maxHeartRate, route.isPresent(), ActivitySource.EXPORT, Optional.empty());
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
