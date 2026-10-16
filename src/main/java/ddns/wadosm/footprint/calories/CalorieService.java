package ddns.wadosm.footprint.calories;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.settings.Settings;
import ddns.wadosm.footprint.settings.SettingsService;
import ddns.wadosm.footprint.settings.SettingsService.BodyDataChanged;
import ddns.wadosm.footprint.store.ActivityStore;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Applies the current body settings to activities: before they are stored, and to all stored ones at startup (so a
 * formula change applies after a deploy) and whenever body parameters or weights change (a weight entry affects every activity until the next entry, so all are recomputed;
 * a thousand activities take milliseconds).
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
public class CalorieService {

    private final CalorieCalculator calculator;
    private final SettingsService settingsService;
    private final ActivityStore activityStore;

    public Activity withCalories(Activity activity) {
        Settings settings = settingsService.get();
        return activity.withCalories(calculator.calculate(activity, settings.body(), settings.weightHistory()));
    }

    public List<Activity> withCalories(List<Activity> activities) {
        Settings settings = settingsService.get();
        return activities.stream()
                .map(activity -> activity.withCalories(calculator.calculate(activity, settings.body(), settings.weightHistory())))
                .toList();
    }

    @EventListener
    public void onBodyDataChanged(BodyDataChanged event) {
        recalculateAll();
    }

    // A deploy may change the formulas; only activities whose result differs are written
    @EventListener
    public void onStartup(StartupEvent event) {
        recalculateAll();
    }

    public int recalculateAll() {
        List<Activity> activities = activityStore.all();
        Map<Long, Optional<Calories>> before = activities.stream().collect(Collectors.toMap(Activity::id, Activity::calories));
        Map<Long, Calories> changed = withCalories(activities).stream()
                .filter(updated -> !updated.calories().equals(before.get(updated.id())))
                .collect(Collectors.toMap(Activity::id, updated -> updated.calories().orElseThrow()));
        activityStore.updateCalories(changed);
        log.info("Calories recalculated: {} of {} activities changed", changed.size(), activities.size());
        return changed.size();
    }
}
