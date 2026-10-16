package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.calories.CalorieFormulas;
import ddns.wadosm.footprint.settings.InvalidSettingsException;
import ddns.wadosm.footprint.settings.Settings;
import ddns.wadosm.footprint.settings.SettingsService;
import ddns.wadosm.footprint.sync.SyncRunner;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.Put;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.List;

@Controller("/api/settings")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class SettingsController {

    private final SettingsService settingsService;
    private final SyncRunner syncRunner;

    @Get
    public SettingsView get() {
        return new SettingsView(settingsService.get(), CalorieFormulas.tableTypes());
    }

    /**
     * Saving body data recalculates every activity's calories.
     */
    @Put
    public HttpResponse<?> save(@Body Settings settings) {
        Settings previous = settingsService.get();
        try {
            Settings saved = settingsService.save(settings);
            if (saved.syncIntervalMinutes() != previous.syncIntervalMinutes() || saved.syncJitterMinutes() != previous.syncJitterMinutes()) {
                syncRunner.reschedule();
            }
            return HttpResponse.ok(new SettingsView(saved, CalorieFormulas.tableTypes()));
        } catch (InvalidSettingsException e) {
            return HttpResponse.badRequest(new Problem("Ustawienia nie zostały zapisane", e.getProblems()));
        }
    }

    @Post("/kill-switch")
    public SettingsView killSwitch(@Body KillSwitch killSwitch) {
        return new SettingsView(settingsService.setKillSwitch(killSwitch.on()), CalorieFormulas.tableTypes());
    }

    @Serdeable
    public record KillSwitch(boolean on) {
    }

    /**
     * @param metTypes sport types with their own MET bands; others use the default MET
     */
    @Serdeable
    public record SettingsView(Settings settings, List<String> metTypes) {
    }
}
