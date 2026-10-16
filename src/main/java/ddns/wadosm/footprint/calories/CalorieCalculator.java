package ddns.wadosm.footprint.calories;

import ddns.wadosm.footprint.activity.Activity;
import jakarta.inject.Singleton;

import java.util.Locale;
import java.util.Optional;

/**
 * Picks the method for an activity and computes net calories (above resting) with {@link CalorieFormulas}. The
 * explanation (Polish, shown in the app) lists every input so the number can be checked by hand.
 */
@Singleton
public class CalorieCalculator {

    private static final double SECONDS_PER_HOUR = 3600.0;
    private static final double SECONDS_PER_MINUTE = 60.0;
    private static final double MS_TO_KMH = 3.6;

    public Calories calculate(Activity activity, BodyProfile profile, WeightHistory weights) {
        Optional<WeightEntry> weight = weights.effectiveOn(activity.localDate());
        if (weight.isEmpty()) {
            return Calories.none("brak wagi w ustawieniach");
        }
        if (activity.movingSeconds() <= 0) {
            return Calories.none("brak czasu ruchu");
        }
        double kg = weight.get().kg();
        String weightNote = weight.get().date().isAfter(activity.localDate()) ? " (najstarszy wpis wagi)" : "";
        Optional<Integer> age = profile.ageOn(activity.localDate());
        Resting resting = resting(profile, kg, age, weightNote);
        double hours = activity.movingSeconds() / SECONDS_PER_HOUR;
        if (activity.averageHeartRate().isPresent() && profile.sex().isPresent() && age.isPresent()) {
            return heartRate(activity, profile.sex().get(), kg, age.get(), resting, hours);
        }
        return met(activity, resting, hours);
    }

    private static Calories heartRate(Activity activity, Sex sex, double kg, int age, Resting resting, double hours) {
        int heartRate = activity.averageHeartRate().orElseThrow();
        double minutes = activity.movingSeconds() / SECONDS_PER_MINUTE;
        double gross = CalorieFormulas.keytelKcalPerMinute(sex, heartRate, kg, age) * minutes;
        double net = CalorieFormulas.netHeartRateKcal(gross, resting.kcalPerHour(), hours);
        return new Calories(Optional.of(net), CalorieMethod.HEART_RATE, format(
                "Keytel: śr. tętno %d bpm, %s, %.0f min → %.0f kcal łącznie − spoczynek %s × %s h",
                heartRate, sexLabel(sex), minutes, gross, resting.explanation(), number(hours)));
    }

    private static Calories met(Activity activity, Resting resting, double hours) {
        double speedKmh = activity.movingSpeed() * MS_TO_KMH;
        CalorieFormulas.MetLookup lookup = CalorieFormulas.met(activity.sportType(), speedKmh);
        double net = CalorieFormulas.netMetKcal(lookup.met(), resting.kcalPerHour(), hours);
        return new Calories(Optional.of(net), CalorieMethod.MET, format(
                "(MET %s − 1) × spoczynek %s × %s h; MET dla %s, %s km/h%s",
                number(lookup.met()), resting.explanation(), number(hours), activity.sportType(), number(speedKmh),
                lookup.known() ? "" : " (typ spoza tabeli)"));
    }

    private static Resting resting(BodyProfile profile, double kg, Optional<Integer> age, String weightNote) {
        if (profile.sex().isPresent() && profile.heightCm().isPresent() && age.isPresent()) {
            double perDay = CalorieFormulas.mifflinRestingKcalPerDay(profile.sex().get(), kg, profile.heightCm().get(), age.get());
            double perHour = CalorieFormulas.restingKcalPerHour(perDay);
            return new Resting(perHour, format("%s kcal/h (Mifflin-St Jeor %.0f kcal/dzień: %s kg%s, %d cm, %d lat)",
                    number(perHour), perDay, number(kg), weightNote, profile.heightCm().get(), age.get()));
        }
        double perHour = CalorieFormulas.classicRestingKcalPerHour(kg);
        return new Resting(perHour, format("%s kcal/h (1 kcal/kg/h przy %s kg%s; brak płci, daty urodzenia lub wzrostu)",
                number(perHour), number(kg), weightNote));
    }

    private static String sexLabel(Sex sex) {
        return sex == Sex.MALE ? "mężczyzna" : "kobieta";
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String format(String pattern, Object... arguments) {
        return String.format(Locale.ROOT, pattern, arguments);
    }

    private record Resting(double kcalPerHour, String explanation) {
    }
}
