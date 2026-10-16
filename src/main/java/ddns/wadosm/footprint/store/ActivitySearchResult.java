package ddns.wadosm.footprint.store;

import ddns.wadosm.footprint.activity.Activity;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * One page of matches plus totals over all matches.
 */
@Serdeable
public record ActivitySearchResult(List<Activity> activities, Totals totals) {

    @Serdeable
    public record Totals(int count, double distanceMeters, long movingSeconds, double kcal) {
    }
}
