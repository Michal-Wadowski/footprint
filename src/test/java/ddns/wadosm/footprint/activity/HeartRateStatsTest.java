package ddns.wadosm.footprint.activity;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HeartRateStatsTest {

    @Test
    void average_is_weighted_by_time_and_skips_dropouts() {
        // 10 s at 100, then a 30 s gap at 160, then a zero reading
        List<Integer> time = List.of(0, 10, 40, 41);
        List<Integer> heartRate = List.of(90, 100, 160, 0);

        assertThat(HeartRateStats.average(heartRate, time)).contains(145);
        assertThat(HeartRateStats.max(heartRate)).contains(160);
    }

    @Test
    void no_series_means_no_values() {
        assertThat(HeartRateStats.average(List.of(), List.of(0, 1))).isEmpty();
        assertThat(HeartRateStats.max(List.of())).isEmpty();
    }
}
