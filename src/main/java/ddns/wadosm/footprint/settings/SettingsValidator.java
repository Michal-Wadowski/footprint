package ddns.wadosm.footprint.settings;

import ddns.wadosm.footprint.calories.WeightEntry;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Rejects settings that would make the request footprint grow (too frequent syncs) or the calories meaningless.
 */
public final class SettingsValidator {

    static final int MIN_INTERVAL_MINUTES = 60;
    static final int MAX_INTERVAL_MINUTES = 7 * 24 * 60;
    private static final int MIN_HEIGHT_CM = 100;
    private static final int MAX_HEIGHT_CM = 250;
    private static final double MIN_WEIGHT_KG = 30;
    private static final double MAX_WEIGHT_KG = 300;
    private static final LocalDate EARLIEST_BIRTH_DATE = LocalDate.of(1900, 1, 1);

    private SettingsValidator() {
    }

    public static List<String> problems(Settings settings, LocalDate today) {
        List<String> problems = new ArrayList<>();
        if (settings.syncIntervalMinutes() < MIN_INTERVAL_MINUTES || settings.syncIntervalMinutes() > MAX_INTERVAL_MINUTES) {
            problems.add("Interwał synchronizacji musi mieć od 1 h do 7 dni");
        }
        if (settings.syncJitterMinutes() < 0 || settings.syncJitterMinutes() > settings.syncIntervalMinutes() / 2) {
            problems.add("Losowe przesunięcie musi mieć od 0 do połowy interwału");
        }
        settings.body().heightCm()
                .filter(height -> height < MIN_HEIGHT_CM || height > MAX_HEIGHT_CM)
                .ifPresent(height -> problems.add("Wzrost musi mieć od 100 do 250 cm"));
        settings.body().birthDate()
                .filter(birth -> birth.isBefore(EARLIEST_BIRTH_DATE) || birth.isAfter(today))
                .ifPresent(birth -> problems.add("Niepoprawna data urodzenia"));
        settings.weights().stream()
                .filter(entry -> entry.kg() < MIN_WEIGHT_KG || entry.kg() > MAX_WEIGHT_KG)
                .findFirst()
                .ifPresent(entry -> problems.add("Waga musi mieć od 30 do 300 kg (" + entry.date() + ")"));
        if (settings.weights().stream().map(WeightEntry::date).distinct().count() != settings.weights().size()) {
            problems.add("Każda data może mieć tylko jeden wpis wagi");
        }
        return problems;
    }
}
