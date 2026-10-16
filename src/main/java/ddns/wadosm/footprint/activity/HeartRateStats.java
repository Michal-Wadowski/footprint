package ddns.wadosm.footprint.activity;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Average and maximum heart rate from the per-point series (activity pages carry no HR average for every type).
 * The average is weighted by the time each sample covers, so gaps in recording do not skew it; zero readings
 * (strap lost contact) are skipped.
 */
public final class HeartRateStats {

    private HeartRateStats() {
    }

    public static Optional<Integer> average(List<Integer> heartRate, List<Integer> time) {
        if (heartRate.isEmpty() || heartRate.size() != time.size()) {
            return Optional.empty();
        }
        double weighted = 0;
        long seconds = 0;
        for (int index = 1; index < heartRate.size(); index++) {
            int interval = time.get(index) - time.get(index - 1);
            if (heartRate.get(index) > 0 && interval > 0) {
                weighted += heartRate.get(index) * (double) interval;
                seconds += interval;
            }
        }
        return seconds > 0 ? Optional.of((int) Math.round(weighted / seconds)) : Optional.empty();
    }

    public static Optional<Integer> max(List<Integer> heartRate) {
        return IntStream.range(0, heartRate.size()).map(heartRate::get).filter(value -> value > 0).boxed().max(Integer::compare);
    }
}
