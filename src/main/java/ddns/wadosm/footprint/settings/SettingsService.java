package ddns.wadosm.footprint.settings;

import ddns.wadosm.footprint.calories.BodyProfile;
import ddns.wadosm.footprint.store.StateStore;
import io.micronaut.context.event.ApplicationEventPublisher;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Settings from the database, defaults from the configuration until first saved. A change of body data is
 * published, so calories are recalculated.
 */
@Singleton
@RequiredArgsConstructor
public class SettingsService {

    static final String KEY = "settings";

    private final StateStore stateStore;
    private final SettingsDefaults defaults;
    private final ApplicationEventPublisher<BodyDataChanged> bodyDataChanged;
    private final Clock clock;

    public Settings get() {
        return stateStore.get(KEY, Settings.class).orElseGet(() -> new Settings(BodyProfile.empty(), List.of(),
                (int) defaults.syncInterval().toMinutes(), (int) defaults.syncJitter().toMinutes(), false));
    }

    /**
     * @throws InvalidSettingsException listing every problem; nothing is saved then
     */
    public Settings save(Settings settings) {
        List<String> problems = SettingsValidator.problems(settings, LocalDate.now(clock));
        if (!problems.isEmpty()) {
            throw new InvalidSettingsException(problems);
        }
        Settings previous = get();
        stateStore.put(KEY, settings);
        if (settings.bodyDiffers(previous)) {
            bodyDataChanged.publishEvent(new BodyDataChanged());
        }
        return settings;
    }

    public Settings setKillSwitch(boolean on) {
        Settings updated = get().withKillSwitch(on);
        stateStore.put(KEY, updated);
        return updated;
    }

    public record BodyDataChanged() {
    }
}
