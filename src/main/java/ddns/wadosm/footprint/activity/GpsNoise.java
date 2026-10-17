package ddns.wadosm.footprint.activity;

import java.util.Arrays;

/**
 * Estimates the GPS noise at each point, in metres per axis, from how far each position is from the straight line
 * between its neighbours. Real movement is nearly straight from one second to the next, so the distance is mostly
 * noise; a rolling median keeps the estimate robust to turns and single bad fixes.
 */
final class GpsNoise {

    private static final int HALF_WINDOW_POINTS = 15;
    private static final double MIN_SIGMA_METERS = 1;
    // The 2D distance to the neighbours' line has a Rayleigh median of sqrt(2 ln 2) times its per-axis sigma, which is
    // sqrt(1.5) times the noise of one position
    private static final double MEDIAN_PER_SIGMA = Math.sqrt(2 * Math.log(2)) * Math.sqrt(1.5);

    private GpsNoise() {
    }

    static double[] sigma(int[] time, double[] x, double[] y) {
        int points = time.length;
        double[] deviation = new double[points];
        for (int index = 1; index + 1 < points; index++) {
            int span = time[index + 1] - time[index - 1];
            double share = span > 0 ? (double) (time[index] - time[index - 1]) / span : 0.5;
            double lineX = x[index - 1] + (x[index + 1] - x[index - 1]) * share;
            double lineY = y[index - 1] + (y[index + 1] - y[index - 1]) * share;
            deviation[index] = Math.hypot(x[index] - lineX, y[index] - lineY);
        }
        if (points > 2) {
            deviation[0] = deviation[1];
            deviation[points - 1] = deviation[points - 2];
        }
        double[] sigma = new double[points];
        for (int index = 0; index < points; index++) {
            double[] window = Arrays.copyOfRange(deviation, Math.max(0, index - HALF_WINDOW_POINTS), Math.min(points, index + HALF_WINDOW_POINTS + 1));
            Arrays.sort(window);
            sigma[index] = Math.max(MIN_SIGMA_METERS, window[window.length / 2] / MEDIAN_PER_SIGMA);
        }
        return sigma;
    }
}
