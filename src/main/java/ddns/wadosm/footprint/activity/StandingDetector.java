package ddns.wadosm.footprint.activity;

import java.util.Arrays;

/**
 * Tells standing from moving, point by point, on positions in metres. Two signals:
 * <ul>
 *     <li>a two-state hidden Markov model over the net speed around each point (the distance between the mean positions
 *     just before and just after it), decoded with Viterbi; switching state has a cost, so short flickers are ignored;</li>
 *     <li>confinement: positions that stay in a small area for minutes and mostly sit still from one second to the
 *     next, as a phone left indoors does while its GPS wanders around with hops that look like walking. Walking in a
 *     small area (a maze, a playground) moves on steadily, so it stays moving.</li>
 * </ul>
 */
final class StandingDetector {

    static final int PAUSE_SECONDS = 300;
    private static final int NET_SPEED_HALF_WINDOW_SECONDS = 4;
    private static final double STANDING_SPEED_SIGMA = 0.15;
    private static final double MOVING_SPEED_SIGMA_SHARE = 0.5;
    private static final double SWITCH_COST = 12;
    private static final int MIN_STANDING_SECONDS = 5;
    private static final int CONFINED_HALF_WINDOW_SECONDS = 150;
    private static final int CONFINED_MIN_COVERAGE_SECONDS = 200;
    private static final double CONFINED_RADIUS_METERS = 25;
    private static final int STILL_HALF_WINDOW_SECONDS = 2;
    private static final double STILL_SPEED = 0.5;
    private static final double CONFINED_MIN_STILL_SHARE = 0.5;
    private static final int STANDING = 0;
    private static final int MOVING = 1;

    private StandingDetector() {
    }

    /**
     * @param movingSpeed the activity's usual speed while moving, m/s
     */
    static boolean[] standing(int[] time, double[] x, double[] y, double[] sigma, double movingSpeed) {
        NetSpeed netSpeed = netSpeed(time, x, y, sigma, NET_SPEED_HALF_WINDOW_SECONDS);
        boolean[] byModel = hiddenMarkovModel(netSpeed, movingSpeed);
        boolean[] confined = confined(time, x, y, sigma, netSpeed(time, x, y, sigma, STILL_HALF_WINDOW_SECONDS).speed());
        boolean[] standing = new boolean[time.length];
        for (int index = 0; index < time.length; index++) {
            standing[index] = byModel[index] || confined[index];
        }
        dropShortStands(time, standing);
        return standing;
    }

    // The noise of the speed follows from the GPS noise and how many points are averaged on each side
    private static NetSpeed netSpeed(int[] time, double[] x, double[] y, double[] sigma, int halfWindowSeconds) {
        Prefix prefix = new Prefix(time, x, y);
        double[] speed = new double[time.length];
        double[] noise = new double[time.length];
        int low = 0;
        int high = 0;
        for (int index = 0; index < time.length; index++) {
            while (time[index] - time[low] > halfWindowSeconds) {
                low++;
            }
            while (high + 1 < time.length && time[high + 1] - time[index] <= halfWindowSeconds) {
                high++;
            }
            double seconds = prefix.meanTime(index, high + 1) - prefix.meanTime(low, index + 1);
            speed[index] = seconds > 0 ? Math.hypot(prefix.meanX(index, high + 1) - prefix.meanX(low, index + 1),
                    prefix.meanY(index, high + 1) - prefix.meanY(low, index + 1)) / seconds : 0;
            noise[index] = seconds > 0 ? sigma[index] * Math.sqrt(1.0 / (index + 1 - low) + 1.0 / (high + 1 - index)) / seconds : 0;
        }
        return new NetSpeed(speed, noise);
    }

    private static boolean[] hiddenMarkovModel(NetSpeed netSpeed, double movingSpeed) {
        double[] speed = netSpeed.speed();
        int points = speed.length;
        double[][] score = new double[points][2];
        int[][] previous = new int[points][2];
        for (int index = 0; index < points; index++) {
            double noise = netSpeed.noise()[index];
            double[] emission = {
                    logNormal(speed[index], 0, Math.hypot(STANDING_SPEED_SIGMA, noise)),
                    logNormal(speed[index], movingSpeed, Math.hypot(MOVING_SPEED_SIGMA_SHARE * movingSpeed, noise))};
            for (int state = STANDING; state <= MOVING; state++) {
                if (index == 0) {
                    score[index][state] = emission[state];
                    continue;
                }
                double stay = score[index - 1][state];
                double change = score[index - 1][1 - state] - SWITCH_COST;
                previous[index][state] = stay >= change ? state : 1 - state;
                score[index][state] = Math.max(stay, change) + emission[state];
            }
        }
        boolean[] standing = new boolean[points];
        int state = score[points - 1][STANDING] >= score[points - 1][MOVING] ? STANDING : MOVING;
        for (int index = points - 1; index >= 0; index--) {
            standing[index] = state == STANDING;
            state = previous[index][state];
        }
        return standing;
    }

    private static double logNormal(double value, double mean, double sigma) {
        double deviation = (value - mean) / sigma;
        return -deviation * deviation / 2 - Math.log(sigma);
    }

    // Radius of gyration of the positions within the window around each point, less the spread the GPS noise alone gives
    private static boolean[] confined(int[] time, double[] x, double[] y, double[] sigma, double[] shortSpeed) {
        Prefix prefix = new Prefix(time, x, y);
        int[] still = new int[time.length + 1];
        for (int index = 0; index < time.length; index++) {
            still[index + 1] = still[index] + (shortSpeed[index] < STILL_SPEED ? 1 : 0);
        }
        boolean[] confined = new boolean[time.length];
        int low = 0;
        int high = 0;
        for (int index = 0; index < time.length; index++) {
            while (time[index] - time[low] > CONFINED_HALF_WINDOW_SECONDS) {
                low++;
            }
            while (high + 1 < time.length && time[high + 1] - time[index] <= CONFINED_HALF_WINDOW_SECONDS) {
                high++;
            }
            confined[index] = time[high] - time[low] >= CONFINED_MIN_COVERAGE_SECONDS
                    && prefix.variance(low, high + 1) - 2 * sigma[index] * sigma[index] < CONFINED_RADIUS_METERS * CONFINED_RADIUS_METERS
                    && still[high + 1] - still[low] >= CONFINED_MIN_STILL_SHARE * (high + 1 - low);
        }
        return confined;
    }

    private static void dropShortStands(int[] time, boolean[] standing) {
        int start = 0;
        while (start < standing.length) {
            int end = start;
            while (end + 1 < standing.length && standing[end + 1] == standing[start]) {
                end++;
            }
            if (standing[start] && time[end] - time[start] < MIN_STANDING_SECONDS) {
                Arrays.fill(standing, start, end + 1, false);
            }
            start = end + 1;
        }
    }

    private record NetSpeed(double[] speed, double[] noise) {
    }

    // Running sums, so the mean and spread of any range cost O(1)
    private static final class Prefix {
        private final double[] time;
        private final double[] x;
        private final double[] y;
        private final double[] squares;

        Prefix(int[] pointTime, double[] pointX, double[] pointY) {
            int points = pointTime.length;
            time = new double[points + 1];
            x = new double[points + 1];
            y = new double[points + 1];
            squares = new double[points + 1];
            for (int index = 0; index < points; index++) {
                time[index + 1] = time[index] + pointTime[index] - pointTime[0];
                x[index + 1] = x[index] + pointX[index];
                y[index + 1] = y[index] + pointY[index];
                squares[index + 1] = squares[index] + pointX[index] * pointX[index] + pointY[index] * pointY[index];
            }
        }

        double meanTime(int from, int to) {
            return (time[to] - time[from]) / (to - from);
        }

        double meanX(int from, int to) {
            return (x[to] - x[from]) / (to - from);
        }

        double meanY(int from, int to) {
            return (y[to] - y[from]) / (to - from);
        }

        double variance(int from, int to) {
            double meanX = meanX(from, to);
            double meanY = meanY(from, to);
            return (squares[to] - squares[from]) / (to - from) - meanX * meanX - meanY * meanY;
        }
    }
}
