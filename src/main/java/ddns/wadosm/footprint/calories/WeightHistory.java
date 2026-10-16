package ddns.wadosm.footprint.calories;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public record WeightHistory(List<WeightEntry> entries) {

    public WeightHistory {
        entries = entries.stream().sorted(Comparator.comparing(WeightEntry::date)).toList();
    }

    /**
     * The latest entry on or before the date. Activities older than the first entry use the first one (marked as
     * such in the explanation), so a history started today still gives the past an estimate.
     */
    public Optional<WeightEntry> effectiveOn(LocalDate date) {
        return entries.stream()
                .filter(entry -> !entry.date().isAfter(date))
                .reduce((earlier, later) -> later)
                .or(() -> entries.stream().findFirst());
    }
}
