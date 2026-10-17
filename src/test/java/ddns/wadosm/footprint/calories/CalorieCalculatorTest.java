package ddns.wadosm.footprint.calories;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivitySource;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CalorieCalculatorTest {

    private static final LocalDate ACTIVITY_DAY = LocalDate.of(2026, 10, 16);
    private static final BodyProfile MAN_180_CM_BORN_1986 = new BodyProfile(Optional.of(Sex.MALE), Optional.of(LocalDate.of(1986, 1, 1)),
            Optional.of(180));
    private static final WeightHistory WEIGHTS = new WeightHistory(List.of(
            new WeightEntry(LocalDate.of(2026, 1, 1), 80.0),
            new WeightEntry(LocalDate.of(2026, 10, 1), 75.0),
            new WeightEntry(LocalDate.of(2026, 11, 1), 70.0)));
    private static final int HOUR = 3600;
    // 6.5 km/h for an hour
    private static final double BRISK_WALK_METERS = 6500;

    private final CalorieCalculator calculator = new CalorieCalculator();

    @Test
    void heart_rate_uses_keytel_with_the_weight_effective_on_the_day() {
        Activity run = activity("Run", 10000, Optional.of(140));

        Calories calories = calculator.calculate(run, MAN_180_CM_BORN_1986, WEIGHTS);

        // Keytel (-55.0969 + 0.6309*140 + 0.1988*75 + 0.2017*40) / 4.184 = 13.434 kcal/min → 806 kcal in total,
        // minus resting 1680 kcal/day (Mifflin-St Jeor) = 70 kcal/h for the hour
        assertThat(calories.method()).isEqualTo(CalorieMethod.HEART_RATE);
        assertThat(calories.kcal()).hasValueSatisfying(kcal -> assertThat(kcal).isCloseTo(736.0, within(1.0)));
        assertThat(calories.explanation()).contains("140 bpm", "806 kcal łącznie", "75.0 kg", "40 lat");
    }

    @Test
    void without_heart_rate_the_met_above_rest_is_scaled_by_mifflin_resting_rate() {
        Calories calories = calculator.calculate(activity("Walk", BRISK_WALK_METERS, Optional.empty()), MAN_180_CM_BORN_1986, WEIGHTS);

        // Walk 6.5 km/h → MET 5.0; RMR 10*75 + 6.25*180 - 5*40 + 5 = 1680 kcal/day = 70 kcal/h; (5.0 - 1) * 70 * 1 h
        assertThat(calories.method()).isEqualTo(CalorieMethod.MET);
        assertThat(calories.kcal()).hasValueSatisfying(kcal -> assertThat(kcal).isCloseTo(280.0, within(0.01)));
        assertThat(calories.explanation()).contains("MET 5.0 − 1", "6.5 km/h", "1680 kcal");
    }

    @Test
    void missing_profile_falls_back_to_one_kcal_per_kg_per_hour() {
        Calories calories = calculator.calculate(activity("Walk", BRISK_WALK_METERS, Optional.of(130)), BodyProfile.empty(), WEIGHTS);

        // (5.0 - 1) * 75 kg * 1 kcal/kg/h * 1 h
        assertThat(calories.method()).as("HR needs sex and age").isEqualTo(CalorieMethod.MET);
        assertThat(calories.kcal()).hasValueSatisfying(kcal -> assertThat(kcal).isCloseTo(300.0, within(0.01)));
    }

    @Test
    void unknown_sport_type_uses_the_default_met_and_says_so() {
        Calories calories = calculator.calculate(activity("Yoga", 0, Optional.empty()), BodyProfile.empty(), WEIGHTS);

        assertThat(calories.kcal()).hasValueSatisfying(kcal -> assertThat(kcal).isCloseTo((CalorieFormulas.DEFAULT_MET - 1) * 75.0, within(0.01)));
        assertThat(calories.explanation()).contains("typ spoza tabeli");
    }

    @Test
    void without_any_weight_nothing_is_computed() {
        Calories calories = calculator.calculate(activity("Run", 10000, Optional.empty()), MAN_180_CM_BORN_1986, new WeightHistory(List.of()));

        assertThat(calories).isEqualTo(Calories.none("brak wagi w ustawieniach"));
    }

    @Test
    void activity_before_the_first_weight_uses_the_first_one() {
        WeightHistory startedLater = new WeightHistory(List.of(new WeightEntry(LocalDate.of(2026, 12, 1), 72.0)));

        Calories calories = calculator.calculate(activity("Walk", BRISK_WALK_METERS, Optional.empty()), BodyProfile.empty(), startedLater);

        assertThat(calories.explanation()).contains("72.0 kg (najstarszy wpis wagi)");
    }

    @Test
    void net_energy_is_never_negative() {
        assertThat(CalorieFormulas.netHeartRateKcal(50, 70, 1)).isZero();
        assertThat(CalorieFormulas.netMetKcal(0.8, 70, 1)).isZero();
    }

    @Test
    void met_bands_pick_the_highest_band_not_above_the_speed() {
        assertThat(CalorieFormulas.met("Run", 10.0).met()).isEqualTo(9.8);
        assertThat(CalorieFormulas.met("TrailRun", 10.0).met()).isEqualTo(9.8);
        assertThat(CalorieFormulas.met("Ride", 18.0).met()).isEqualTo(6.8);
        assertThat(CalorieFormulas.met("Walk", 1.0).met()).isEqualTo(2.0);
    }

    private static Activity activity(String sportType, double meters, Optional<Integer> heartRate) {
        return new Activity(1, "a", "", sportType, ACTIVITY_DAY.atTime(12, 0).toInstant(ZoneOffset.UTC), 0, meters, HOUR, HOUR,
                Optional.empty(), false, false, heartRate, heartRate, false, Optional.empty(), ActivitySource.STRAVA, Optional.empty());
    }
}
