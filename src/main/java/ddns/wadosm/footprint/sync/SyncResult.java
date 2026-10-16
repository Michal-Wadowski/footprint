package ddns.wadosm.footprint.sync;

import io.micronaut.serde.annotation.Serdeable;

/**
 * @param pending new activities left for the next run (the per-run limit was reached)
 */
@Serdeable
public record SyncResult(int added, int updated, int pending, int requests) {
}
