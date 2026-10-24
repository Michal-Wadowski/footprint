package ddns.wadosm.footprint.sync;

import io.micronaut.serde.annotation.Serdeable;

/**
 * @param updated activities changed on Strava, refetched ones (cropped track) included
 * @param pending new or cropped activities left for the next run (the per-run limit was reached)
 */
@Serdeable
public record SyncResult(int added, int updated, int pending, int requests) {
}
