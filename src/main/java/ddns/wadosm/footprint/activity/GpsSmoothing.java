package ddns.wadosm.footprint.activity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Rebuilds a route (with GPS errors already removed by {@link GpsFilter}) the way people move: standing still, or going
 * straight at a steady speed for a while.
 * <ol>
 *     <li>{@link StandingDetector} finds where the athlete stood; each stand becomes one point (the median of its
 *     positions), so GPS wander while standing adds no distance.</li>
 *     <li>Between stands, {@link ConstantVelocityFit} replaces the zigzag with straight legs at constant speed. Legs
 *     slower than {@link #STANDING_SPEED} count as standing too. Neighbouring legs meet at their common point, and a
 *     leg next to a stand starts or ends at it.</li>
 * </ol>
 * Distance and moving time are measured on the result, without the gaps of pauses. Every point keeps its index, time
 * and other series.
 */
public final class GpsSmoothing {

    private static final double STANDING_SPEED = 0.3;
    private static final double METERS_PER_RADIAN = 6_371_000;
    private static final int MIN_LEG_POINTS = 3;

    private GpsSmoothing() {
    }

    /**
     * @param movingSpeed the activity's usual speed while moving, m/s
     */
    public static Optional<Smoothed> smooth(Route route, double movingSpeed) {
        int points = route.latitude().size();
        if (points < 2 || route.time().size() != points || movingSpeed <= 0) {
            return Optional.empty();
        }
        double latitude0 = route.latitude().getFirst();
        double longitude0 = route.longitude().getFirst();
        double scaleX = Math.cos(Math.toRadians(latitude0)) * Math.toRadians(1) * METERS_PER_RADIAN;
        double scaleY = Math.toRadians(1) * METERS_PER_RADIAN;
        int[] time = route.time().stream().mapToInt(Integer::intValue).toArray();
        double[] x = route.longitude().stream().mapToDouble(longitude -> (longitude - longitude0) * scaleX).toArray();
        double[] y = route.latitude().stream().mapToDouble(latitude -> (latitude - latitude0) * scaleY).toArray();

        double[] sigma = GpsNoise.sigma(time, x, y);
        boolean[] standing = StandingDetector.standing(time, x, y, sigma, movingSpeed);
        double[] smoothX = x.clone();
        double[] smoothY = y.clone();
        collapseStands(standing, x, y, smoothX, smoothY);
        straightenMoves(time, standing, x, y, sigma, smoothX, smoothY);

        List<Double> latitude = new ArrayList<>(points);
        List<Double> longitude = new ArrayList<>(points);
        List<Double> distance = new ArrayList<>(points);
        double meters = 0;
        int movingSeconds = 0;
        for (int index = 0; index < points; index++) {
            // Like Strava, nothing is counted across a pause: where the athlete went meanwhile is unknown
            int seconds = index > 0 ? time[index] - time[index - 1] : StandingDetector.PAUSE_SECONDS;
            if (seconds < StandingDetector.PAUSE_SECONDS) {
                meters += Math.hypot(smoothX[index] - smoothX[index - 1], smoothY[index] - smoothY[index - 1]);
                if (!(standing[index] && standing[index - 1])) {
                    movingSeconds += seconds;
                }
            }
            latitude.add(latitude0 + smoothY[index] / scaleY);
            longitude.add(longitude0 + smoothX[index] / scaleX);
            distance.add(meters);
        }
        Route smoothed = new Route(route.activityId(), latitude, longitude, route.hidden(), route.time(), distance, route.altitude(),
                route.heartRate(), route.cadence());
        return Optional.of(new Smoothed(smoothed, meters, movingSeconds));
    }

    private static void collapseStands(boolean[] standing, double[] x, double[] y, double[] smoothX, double[] smoothY) {
        int start = 0;
        while (start < standing.length) {
            int end = runEnd(standing, start);
            if (standing[start]) {
                double medianX = median(x, start, end + 1);
                double medianY = median(y, start, end + 1);
                Arrays.fill(smoothX, start, end + 1, medianX);
                Arrays.fill(smoothY, start, end + 1, medianY);
            }
            start = end + 1;
        }
    }

    // Moving stretches end at a stand or at a pause, after which the athlete may be anywhere
    private static void straightenMoves(int[] time, boolean[] standing, double[] x, double[] y, double[] sigma, double[] smoothX,
                                        double[] smoothY) {
        int start = 0;
        while (start < standing.length) {
            if (standing[start]) {
                start++;
                continue;
            }
            int end = start;
            while (end + 1 < standing.length && !standing[end + 1] && time[end + 1] - time[end] < StandingDetector.PAUSE_SECONDS) {
                end++;
            }
            boolean standBefore = start > 0 && standing[start - 1] && time[start] - time[start - 1] < StandingDetector.PAUSE_SECONDS;
            boolean standAfter = end + 1 < standing.length && standing[end + 1] && time[end + 1] - time[end] < StandingDetector.PAUSE_SECONDS;
            double[] first = standBefore ? new double[]{smoothX[start - 1], smoothY[start - 1]} : null;
            double[] last = standAfter ? new double[]{smoothX[end + 1], smoothY[end + 1]} : null;
            if (end + 1 - start >= MIN_LEG_POINTS) {
                straighten(time, x, y, sigma, start, end + 1, first, last, standing, smoothX, smoothY);
            }
            start = end + 1;
        }
    }

    private static void straighten(int[] time, double[] x, double[] y, double[] sigma, int from, int to, double[] first, double[] last,
                                   boolean[] standing, double[] smoothX, double[] smoothY) {
        List<ConstantVelocityFit.Leg> legs = ConstantVelocityFit.legs(time, x, y, sigma, from, to);
        // Knots: (seconds from the stretch's start, x, y), joining consecutive legs
        List<double[]> knots = new ArrayList<>();
        ConstantVelocityFit.Leg firstLeg = legs.getFirst();
        knots.add(first != null ? new double[]{0, first[0], first[1]} : point(firstLeg, 0));
        for (int index = 0; index + 1 < legs.size(); index++) {
            ConstantVelocityFit.Leg leg = legs.get(index);
            ConstantVelocityFit.Leg next = legs.get(index + 1);
            double seconds = (leg.endTime() + next.startTime()) / 2;
            if (slow(leg)) {
                knots.add(new double[]{seconds, mean(x, from + leg.start(), from + leg.end()), mean(y, from + leg.start(), from + leg.end())});
            } else if (slow(next)) {
                knots.add(new double[]{seconds, mean(x, from + next.start(), from + next.end()), mean(y, from + next.start(), from + next.end())});
            } else {
                knots.add(new double[]{seconds, (leg.xAt(seconds) + next.xAt(seconds)) / 2, (leg.yAt(seconds) + next.yAt(seconds)) / 2});
            }
        }
        ConstantVelocityFit.Leg lastLeg = legs.getLast();
        double endSeconds = time[to - 1] - time[from];
        knots.add(last != null ? new double[]{endSeconds, last[0], last[1]} : point(lastLeg, endSeconds));
        int knot = 0;
        for (int index = from; index < to; index++) {
            double seconds = time[index] - time[from];
            while (knot + 2 < knots.size() && knots.get(knot + 1)[0] <= seconds) {
                knot++;
            }
            double[] a = knots.get(knot);
            double[] b = knots.get(knot + 1);
            double share = b[0] > a[0] ? Math.clamp((seconds - a[0]) / (b[0] - a[0]), 0, 1) : 0;
            smoothX[index] = a[1] + (b[1] - a[1]) * share;
            smoothY[index] = a[2] + (b[2] - a[2]) * share;
        }
        legs.stream().filter(GpsSmoothing::slow).forEach(leg -> Arrays.fill(standing, from + leg.start(), from + leg.end(), true));
    }

    private static boolean slow(ConstantVelocityFit.Leg leg) {
        return leg.speed() < STANDING_SPEED;
    }

    private static double[] point(ConstantVelocityFit.Leg leg, double seconds) {
        return new double[]{seconds, leg.xAt(seconds), leg.yAt(seconds)};
    }

    private static int runEnd(boolean[] flags, int start) {
        int end = start;
        while (end + 1 < flags.length && flags[end + 1] == flags[start]) {
            end++;
        }
        return end;
    }

    private static double median(double[] values, int from, int to) {
        double[] sorted = Arrays.copyOfRange(values, from, to);
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static double mean(double[] values, int from, int to) {
        return Arrays.stream(values, from, to).average().orElseThrow();
    }

    /**
     * @param meters        length of the smoothed route
     * @param movingSeconds time not spent standing or paused
     */
    public record Smoothed(Route route, double meters, int movingSeconds) {
    }
}
