package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.settings.SettingsService;
import ddns.wadosm.footprint.store.StateStore;
import ddns.wadosm.footprint.strava.http.OutboundPolicy;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.util.Optional;

/**
 * Reads the kill switch and the block from the database before every request, so flipping the switch in the app stops
 * a run between two requests.
 */
@Singleton
@RequiredArgsConstructor
public class StravaOutboundPolicy implements OutboundPolicy {

    private final SettingsService settingsService;
    private final StateStore stateStore;

    @Override
    public Optional<String> refusal() {
        if (settingsService.get().killSwitch()) {
            return Optional.of("Wyłącznik awaryjny jest włączony");
        }
        return SyncStateStore.load(stateStore).block()
                .map(block -> "Synchronizacja wstrzymana do potwierdzenia: " + block.reason());
    }
}
