package ddns.wadosm.footprint.calories;

import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Every formula and constant used to estimate calories, in one place to tweak. Strava's own calories are never used.
 * <p>
 * All results are <b>net</b>: energy spent above resting, i.e. the extra burned compared to doing nothing for the same
 * time. Resting energy comes from the resting metabolic rate (section 3).
 *
 * <h2>1. Heart rate (used when the activity has heart rate data)</h2>
 * Keytel L.R. et al. (2005), "Prediction of energy expenditure from heart rate monitoring during submaximal
 * exercise", J Sports Sci 23(3):289-297, equations without VO2max, which give total (gross) energy:
 * <pre>
 *   men:   kcal/min = (-55.0969 + 0.6309 HR + 0.1988 W + 0.2017 A) / 4.184
 *   women: kcal/min = (-20.4022 + 0.4472 HR - 0.1263 W + 0.0740 A) / 4.184
 *   net kcal = Keytel kcal/min × minutes − resting kcal/h × hours
 * </pre>
 * HR = average heart rate (bpm), W = weight (kg), A = age (years), over the moving time. Needs sex and birth date.
 *
 * <h2>2. MET (no heart rate)</h2>
 * MET by sport type and average moving speed from the Compendium of Physical Activities (Ainsworth et al. 2011; the
 * 2024 update keeps these activities at practically the same values). MET is a multiple of the resting rate, so resting
 * is 1 MET and the net part is (MET − 1):
 * <pre>
 *   net kcal = (MET − 1) × resting kcal/h × hours
 * </pre>
 *
 * <h2>3. Resting rate</h2>
 * Mifflin-St Jeor (1990), individualised as the Compendium recommends:
 * <pre>
 *   RMR kcal/day = 10 W + 6.25 H − 5 A + 5 (men), − 161 (women); H = height (cm); resting kcal/h = RMR / 24
 * </pre>
 * Without sex, birth date or height the classic 1 kcal per kg per hour is used and the explanation says so.
 *
 * <h2>4. MET table</h2>
 * {@link #MET_BY_SPEED}: per sport type, MET from a speed (km/h) upwards; a type missing here uses
 * {@link #DEFAULT_MET}. Speeds below a type's first band use that band.
 */
public final class CalorieFormulas {

    public static final double DEFAULT_MET = 4.0;
    public static final double KCAL_PER_KJ = 4.184;

    private static final double KEYTEL_MALE_CONSTANT = -55.0969;
    private static final double KEYTEL_MALE_HEART_RATE = 0.6309;
    private static final double KEYTEL_MALE_WEIGHT = 0.1988;
    private static final double KEYTEL_MALE_AGE = 0.2017;
    private static final double KEYTEL_FEMALE_CONSTANT = -20.4022;
    private static final double KEYTEL_FEMALE_HEART_RATE = 0.4472;
    private static final double KEYTEL_FEMALE_WEIGHT = -0.1263;
    private static final double KEYTEL_FEMALE_AGE = 0.0740;

    private static final double MIFFLIN_WEIGHT = 10.0;
    private static final double MIFFLIN_HEIGHT = 6.25;
    private static final double MIFFLIN_AGE = 5.0;
    private static final double MIFFLIN_MALE_CONSTANT = 5.0;
    private static final double MIFFLIN_FEMALE_CONSTANT = -161.0;
    private static final double HOURS_PER_DAY = 24.0;
    private static final double RESTING_MET = 1.0;
    private static final double CLASSIC_RESTING_KCAL_PER_KG_HOUR = 1.0;

    /**
     * Sport type → (speed km/h from which the value applies → MET). Compendium 2011 codes in comments.
     */
    public static final Map<String, NavigableMap<Double, Double>> MET_BY_SPEED = Map.of(
            "Walk", bands(
                    0.0, 2.0,     // 17150 walking, < 2.0 mph, strolling, very slow
                    3.2, 2.8,     // 17151 2.0 mph, level, slow pace
                    4.0, 3.0,     // 17152 2.5 mph
                    4.5, 3.5,     // 17190 2.8-3.2 mph, moderate pace
                    5.6, 4.3,     // 17200 3.5 mph, brisk
                    6.4, 5.0,     // 17220 4.0 mph, very brisk
                    7.2, 7.0,     // 17230 4.5 mph, very, very brisk
                    8.0, 8.3),    // 17231 5.0 mph
            "Run", bands(
                    0.0, 6.0,     // 12020 jogging, general (≤ 4 mph)
                    8.0, 8.3,     // 12030 5 mph (12 min/mile)
                    8.4, 9.0,     // 12040 5.2 mph
                    9.7, 9.8,     // 12050 6 mph (10 min/mile)
                    10.8, 10.5,   // 12060 6.7 mph
                    11.3, 11.0,   // 12070 7 mph
                    12.1, 11.5,   // 12080 7.5 mph
                    12.9, 11.8,   // 12090 8 mph
                    13.8, 12.3,   // 12100 8.6 mph
                    14.5, 12.8,   // 12110 9 mph
                    16.1, 14.5,   // 12120 10 mph
                    17.7, 16.0,   // 12130 11 mph
                    19.3, 19.0),  // 12132 12 mph
            "Ride", bands(
                    0.0, 4.0,     // 01010 bicycling, < 10 mph, leisure
                    16.1, 6.8,    // 01020 10-11.9 mph, light effort
                    19.3, 8.0,    // 01030 12-13.9 mph, moderate
                    22.5, 10.0,   // 01040 14-15.9 mph, vigorous
                    25.7, 12.0,   // 01050 16-19 mph, racing
                    32.2, 15.8),  // 01060 > 20 mph
            "Hike", bands(0.0, 6.0),       // 17080 hiking, cross country
            "Canoeing", bands(0.0, 3.5));  // 18080 canoeing, rowing, 2.0-3.9 mph, light effort

    /**
     * Strava sport types that share another type's MET bands.
     */
    public static final Map<String, String> SAME_MET_AS = Map.of(
            "TrailRun", "Run",
            "VirtualRun", "Run",
            "GravelRide", "Ride",
            "VirtualRide", "Ride",
            "Kayaking", "Canoeing");

    private CalorieFormulas() {
    }

    public static double keytelKcalPerMinute(Sex sex, int heartRate, double weightKg, int age) {
        double kilojoulesPerMinute = switch (sex) {
            case MALE -> KEYTEL_MALE_CONSTANT + KEYTEL_MALE_HEART_RATE * heartRate + KEYTEL_MALE_WEIGHT * weightKg + KEYTEL_MALE_AGE * age;
            case FEMALE -> KEYTEL_FEMALE_CONSTANT + KEYTEL_FEMALE_HEART_RATE * heartRate + KEYTEL_FEMALE_WEIGHT * weightKg
                    + KEYTEL_FEMALE_AGE * age;
        };
        return Math.max(0, kilojoulesPerMinute / KCAL_PER_KJ);
    }

    public static double mifflinRestingKcalPerDay(Sex sex, double weightKg, int heightCm, int age) {
        double base = MIFFLIN_WEIGHT * weightKg + MIFFLIN_HEIGHT * heightCm - MIFFLIN_AGE * age;
        return base + (sex == Sex.MALE ? MIFFLIN_MALE_CONSTANT : MIFFLIN_FEMALE_CONSTANT);
    }

    public static double restingKcalPerHour(double restingKcalPerDay) {
        return restingKcalPerDay / HOURS_PER_DAY;
    }

    // Classic assumption when the body data for Mifflin-St Jeor is incomplete
    public static double classicRestingKcalPerHour(double weightKg) {
        return CLASSIC_RESTING_KCAL_PER_KG_HOUR * weightKg;
    }

    public static double netMetKcal(double met, double restingKcalPerHour, double hours) {
        return Math.max(0, (met - RESTING_MET) * restingKcalPerHour * hours);
    }

    public static double netHeartRateKcal(double grossKcal, double restingKcalPerHour, double hours) {
        return Math.max(0, grossKcal - restingKcalPerHour * hours);
    }

    /**
     * @return MET and whether the sport type was found in the table
     */
    public static MetLookup met(String sportType, double speedKmh) {
        String tableType = SAME_MET_AS.getOrDefault(sportType, sportType);
        NavigableMap<Double, Double> bands = MET_BY_SPEED.get(tableType);
        if (bands == null) {
            return new MetLookup(DEFAULT_MET, false);
        }
        return new MetLookup(Optional.ofNullable(bands.floorEntry(speedKmh)).orElse(bands.firstEntry()).getValue(), true);
    }

    // Listed for the settings page: which sport types have their own bands
    public static List<String> tableTypes() {
        return MET_BY_SPEED.keySet().stream().sorted().toList();
    }

    private static NavigableMap<Double, Double> bands(double... speedThenMet) {
        NavigableMap<Double, Double> bands = new TreeMap<>();
        for (int index = 0; index < speedThenMet.length; index += 2) {
            bands.put(speedThenMet[index], speedThenMet[index + 1]);
        }
        return bands;
    }

    public record MetLookup(double met, boolean known) {
    }
}
