package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.strava.ErrorCategory;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

@Serdeable
public record SyncError(ErrorCategory category, String message, Instant at) {
}
