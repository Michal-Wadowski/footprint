package ddns.wadosm.footprint.activity;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a moving stretch into legs walked or ridden straight at a constant speed: least squares of a line in time,
 * p(t) = p0 + v t, per leg, with the legs chosen by optimal change-point detection (PELT, Killick et al. 2012). Each
 * leg costs a penalty, so the GPS jitter around a straight line does not open a new one, but a real turn does. Each
 * point is weighted by its GPS noise, so a noisy stretch needs a bigger deviation to count as a turn.
 */
final class ConstantVelocityFit {

    private static final double LEG_PENALTY = 20;

    private final double[] time;
    private final Sums x;
    private final Sums y;
    private final double[] weight;
    private final double[] timeSum;
    private final double[] timeSquares;

    private ConstantVelocityFit(int[] pointTime, double[] pointX, double[] pointY, double[] sigma, int from, int to) {
        int points = to - from;
        time = new double[points];
        weight = new double[points + 1];
        timeSum = new double[points + 1];
        timeSquares = new double[points + 1];
        double[] pointWeight = new double[points];
        for (int index = 0; index < points; index++) {
            // Relative to the stretch's start: absolute seconds squared would lose precision in the sums
            time[index] = pointTime[from + index] - pointTime[from];
            pointWeight[index] = 1 / (sigma[from + index] * sigma[from + index]);
            weight[index + 1] = weight[index] + pointWeight[index];
            timeSum[index + 1] = timeSum[index] + pointWeight[index] * time[index];
            timeSquares[index + 1] = timeSquares[index] + pointWeight[index] * time[index] * time[index];
        }
        x = new Sums(time, pointWeight, pointX, from);
        y = new Sums(time, pointWeight, pointY, from);
    }

    /**
     * @return the legs of points {@code from} (inclusive) to {@code to} (exclusive), indices relative to {@code from}
     */
    static List<Leg> legs(int[] pointTime, double[] pointX, double[] pointY, double[] sigma, int from, int to) {
        return new ConstantVelocityFit(pointTime, pointX, pointY, sigma, from, to).pelt();
    }

    private List<Leg> pelt() {
        int points = time.length;
        double[] best = new double[points + 1];
        int[] legStart = new int[points + 1];
        best[0] = -LEG_PENALTY;
        List<Integer> candidates = new ArrayList<>(List.of(0));
        for (int end = 1; end <= points; end++) {
            double[] costs = new double[candidates.size()];
            best[end] = Double.POSITIVE_INFINITY;
            for (int candidate = 0; candidate < costs.length; candidate++) {
                int start = candidates.get(candidate);
                costs[candidate] = best[start] + cost(start, end);
                if (costs[candidate] + LEG_PENALTY < best[end]) {
                    best[end] = costs[candidate] + LEG_PENALTY;
                    legStart[end] = start;
                }
            }
            List<Integer> kept = new ArrayList<>();
            for (int candidate = 0; candidate < costs.length; candidate++) {
                if (costs[candidate] <= best[end]) {
                    kept.add(candidates.get(candidate));
                }
            }
            kept.add(end);
            candidates = kept;
        }
        List<Leg> legs = new ArrayList<>();
        for (int end = points; end > 0; end = legStart[end]) {
            legs.addFirst(leg(legStart[end], end));
        }
        return legs;
    }

    private double cost(int start, int end) {
        return x.line(this, start, end).squaredError() + y.line(this, start, end).squaredError();
    }

    private Leg leg(int start, int end) {
        Line lineX = x.line(this, start, end);
        Line lineY = y.line(this, start, end);
        return new Leg(start, end, time[start], time[end - 1], lineX.at(0), lineX.velocity(), lineY.at(0), lineY.velocity());
    }

    /**
     * Points {@code start} to {@code end} (exclusive) at p(t) = p0 + v t, t in seconds from the stretch's start.
     */
    record Leg(int start, int end, double startTime, double endTime, double x0, double velocityX, double y0, double velocityY) {

        double speed() {
            return Math.hypot(velocityX, velocityY);
        }

        double xAt(double seconds) {
            return x0 + velocityX * seconds;
        }

        double yAt(double seconds) {
            return y0 + velocityY * seconds;
        }
    }

    private record Line(double intercept, double velocity, double squaredError) {

        double at(double seconds) {
            return intercept + velocity * seconds;
        }
    }

    private static final class Sums {
        private final double[] value;
        private final double[] valueTime;
        private final double[] squares;

        Sums(double[] time, double[] weight, double[] position, int from) {
            int points = time.length;
            value = new double[points + 1];
            valueTime = new double[points + 1];
            squares = new double[points + 1];
            for (int index = 0; index < points; index++) {
                double p = position[from + index];
                value[index + 1] = value[index] + weight[index] * p;
                valueTime[index + 1] = valueTime[index] + weight[index] * p * time[index];
                squares[index + 1] = squares[index] + weight[index] * p * p;
            }
        }

        Line line(ConstantVelocityFit fit, int start, int end) {
            double n = fit.weight[end] - fit.weight[start];
            double t = fit.timeSum[end] - fit.timeSum[start];
            double tt = fit.timeSquares[end] - fit.timeSquares[start];
            double p = value[end] - value[start];
            double pt = valueTime[end] - valueTime[start];
            double pp = squares[end] - squares[start];
            double determinant = n * tt - t * t;
            double velocity = determinant > 0 ? (n * pt - t * p) / determinant : 0;
            double intercept = (p - velocity * t) / n;
            double error = pp - 2 * intercept * p - 2 * velocity * pt + n * intercept * intercept + 2 * intercept * velocity * t
                    + velocity * velocity * tt;
            return new Line(intercept, velocity, Math.max(0, error));
        }
    }
}
