package ddns.wadosm.footprint.settings;

import ddns.wadosm.footprint.calories.BodyProfile;
import ddns.wadosm.footprint.calories.WeightEntry;
import ddns.wadosm.footprint.calories.WeightHistory;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;
import java.util.Optional;

/**
 * Everything changed on the Settings page.
 *
 * @param killSwitch when on, nothing at all is sent to Strava
 */
@Serdeable
public record Settings(BodyProfile body,
                       List<WeightEntry> weights,
                       int syncIntervalMinutes,
                       int syncJitterMinutes,
                       boolean killSwitch) {

    public Settings {
        body = Optional.ofNullable(body).orElseGet(BodyProfile::empty);
        weights = List.copyOf(Optional.ofNullable(weights).orElseGet(List::of));
    }

    public WeightHistory weightHistory() {
        return new WeightHistory(weights);
    }

    public Settings withKillSwitch(boolean on) {
        return new Settings(body, weights, syncIntervalMinutes, syncJitterMinutes, on);
    }

    /**
     * Whether the change affects computed calories.
     */
    public boolean bodyDiffers(Settings other) {
        return !body.equals(other.body) || !weightHistory().equals(other.weightHistory());
    }
}
