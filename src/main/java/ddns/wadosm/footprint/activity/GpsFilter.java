package ddns.wadosm.footprint.activity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Removes GPS errors from a route: jumps and drifts the athlete could not have made at a sane speed for the sport, and
 * stretches recorded after the activity in a vehicle.
 * <p>
 * Keeps the largest set of points in which each point is reachable from the previous kept one at a maximum speed
 * (plus position noise): {@link #TYPICAL_SPEED_FACTOR} times the activity's own average moving speed, within the
 * sport's bounds. Tied to the activity's pace, it also catches a phone that "runs on" while the athlete waits at a
 * crossing and then snaps back: the way back is too fast for this athlete, though not for the sport. A point that no recent point can reach starts a new piece of the route at a cost of
 * {@link #BREAK_PENALTY_POINTS}, so a long genuine relocation survives but a short excursion that has to jump back
 * is dropped. After a pause of {@link #PAUSE_SECONDS} any position is allowed.
 * <p>
 * A drift can still pass when the athlete stood long enough for the way back to look possible. So a second pass looks
 * at the links left between kept points: one longer than {@link #SNAP_MIN_METERS} and faster than
 * {@link #TYPICAL_SPEED_FACTOR} times the athlete's pace is a snap back to the true position. The drift began at the
 * kept point nearest to that position within {@link #SNAP_LOOKBACK_SECONDS}; everything after it up to the snap goes.
 */
public final class GpsFilter {

    private static final Map<String, SpeedBounds> SPEED_BOUNDS_BY_SPORT = Map.of(
            "Walk", new SpeedBounds(3.5, 4),
            "Hike", new SpeedBounds(3.5, 4),
            "Run", new SpeedBounds(4.5, 8),
            "Ride", new SpeedBounds(10, 25),
            "Canoeing", new SpeedBounds(3, 6));
    private static final SpeedBounds DEFAULT_SPEED_BOUNDS = new SpeedBounds(5, 15);
    private static final double TYPICAL_SPEED_FACTOR = 2;
    private static final double SNAP_MIN_METERS = 20;
    private static final int SNAP_LOOKBACK_SECONDS = 60;
    private static final double POSITION_NOISE_METERS = 5;
    private static final int LOOKBACK_POINTS = 120;
    private static final int BREAK_PENALTY_POINTS = 30;
    private static final int PAUSE_SECONDS = 300;
    private static final double METERS_PER_RADIAN = 6_371_000;
    private static final int NONE = -1;

    private GpsFilter() {
    }

    /**
     * @param movingSpeed the activity's average moving speed, m/s; zero when unknown
     */
    public static Filtered filter(Route route, String sportType, double movingSpeed) {
        int points = route.latitude().size();
        if (points < 2 || route.time().size() != points) {
            return new Filtered(route, 0);
        }
        boolean[] kept = keptPoints(route, SPEED_BOUNDS_BY_SPORT.getOrDefault(sportType, DEFAULT_SPEED_BOUNDS).maxSpeed(movingSpeed));
        if (movingSpeed > 0) {
            dropSnappedDrifts(route, kept, TYPICAL_SPEED_FACTOR * movingSpeed);
        }
        int removed = (int) IntStream.range(0, points).filter(index -> !kept[index]).count();
        if (removed == 0) {
            return new Filtered(route, 0);
        }
        List<Double> distance = keptDistance(route, kept);
        Route filtered = new Route(route.activityId(), keep(route.latitude(), kept), keep(route.longitude(), kept),
                keep(route.hidden(), kept), keep(route.time(), kept), distance, keep(route.altitude(), kept),
                keep(route.heartRate(), kept), keep(route.cadence(), kept));
        return new Filtered(filtered, removed);
    }

    // Longest chain of mutually reachable points, by dynamic programming over a bounded look-back
    private static boolean[] keptPoints(Route route, double maxSpeed) {
        int points = route.latitude().size();
        double[] latitude = radians(route.latitude());
        double[] longitude = radians(route.longitude());
        int[] score = new int[points];
        int[] previous = new int[points];
        for (int index = 0; index < points; index++) {
            score[index] = 1;
            previous[index] = NONE;
            for (int earlier = Math.max(0, index - LOOKBACK_POINTS); earlier < index; earlier++) {
                int seconds = Math.max(0, route.time().get(index) - route.time().get(earlier));
                boolean reachable = seconds >= PAUSE_SECONDS
                        || meters(latitude, longitude, earlier, index) <= maxSpeed * seconds + POSITION_NOISE_METERS;
                int candidate = score[earlier] + 1 - (reachable ? 0 : BREAK_PENALTY_POINTS);
                if (candidate > score[index]) {
                    score[index] = candidate;
                    previous[index] = earlier;
                }
            }
        }
        boolean[] kept = new boolean[points];
        int last = IntStream.range(0, points).reduce((best, index) -> score[index] >= score[best] ? index : best).orElseThrow();
        for (int index = last; index != NONE; index = previous[index]) {
            kept[index] = true;
        }
        return kept;
    }

    private static void dropSnappedDrifts(Route route, boolean[] kept, double snapSpeed) {
        double[] latitude = radians(route.latitude());
        double[] longitude = radians(route.longitude());
        int before = NONE;
        for (int index = 0; index < kept.length; index++) {
            if (!kept[index]) {
                continue;
            }
            if (before != NONE) {
                int seconds = route.time().get(index) - route.time().get(before);
                double meters = meters(latitude, longitude, before, index);
                if (seconds < PAUSE_SECONDS && meters > SNAP_MIN_METERS && meters > snapSpeed * Math.max(seconds, 1)) {
                    dropDrift(route, kept, latitude, longitude, before, index);
                }
            }
            before = index;
        }
    }

    private static void dropDrift(Route route, boolean[] kept, double[] latitude, double[] longitude, int snapFrom, int snapTo) {
        int start = snapFrom;
        double nearest = meters(latitude, longitude, snapFrom, snapTo);
        for (int index = snapFrom; index >= 0 && route.time().get(snapTo) - route.time().get(index) <= SNAP_LOOKBACK_SECONDS; index--) {
            if (kept[index] && meters(latitude, longitude, index, snapTo) < nearest) {
                nearest = meters(latitude, longitude, index, snapTo);
                start = index;
            }
        }
        double farthest = 0;
        for (int index = start + 1; index <= snapFrom; index++) {
            if (kept[index]) {
                farthest = Math.max(farthest, meters(latitude, longitude, index, snapTo));
            }
        }
        if (farthest - nearest > SNAP_MIN_METERS) {
            Arrays.fill(kept, start + 1, snapFrom + 1, false);
        }
    }

    // Recorded steps between neighbours that stay (Strava's distance is smoothed), straight lines over the gaps
    private static List<Double> keptDistance(Route route, boolean[] kept) {
        List<Double> distance = new ArrayList<>();
        int previous = NONE;
        double total = 0;
        for (int index = 0; index < kept.length; index++) {
            if (!kept[index]) {
                continue;
            }
            if (previous != NONE) {
                total += index == previous + 1 && !route.distance().isEmpty()
                        ? route.distance().get(index) - route.distance().get(previous)
                        : Haversine.meters(route.latitude().get(previous), route.longitude().get(previous),
                        route.latitude().get(index), route.longitude().get(index));
            }
            distance.add(total);
            previous = index;
        }
        return distance;
    }

    // Equirectangular: exact enough for points seconds apart, and this runs millions of times per activity
    private static double meters(double[] latitude, double[] longitude, int from, int to) {
        double x = (longitude[to] - longitude[from]) * Math.cos((latitude[to] + latitude[from]) / 2);
        double y = latitude[to] - latitude[from];
        return Math.hypot(x, y) * METERS_PER_RADIAN;
    }

    private static double[] radians(List<Double> degrees) {
        return degrees.stream().mapToDouble(Math::toRadians).toArray();
    }

    // Columns without data stay empty (a route read back from the database has null for them)
    private static <T> List<T> keep(List<T> column, boolean[] kept) {
        return column == null || column.size() != kept.length ? column : IntStream.range(0, kept.length).filter(index -> kept[index]).mapToObj(column::get).toList();
    }

    public record Filtered(Route route, int removedPoints) {
    }

    private record SpeedBounds(double floor, double cap) {

        double maxSpeed(double movingSpeed) {
            return movingSpeed > 0 ? Math.clamp(TYPICAL_SPEED_FACTOR * movingSpeed, floor, cap) : cap;
        }
    }
}
