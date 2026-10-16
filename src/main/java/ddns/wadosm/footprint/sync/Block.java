package ddns.wadosm.footprint.sync;

import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

/**
 * Set when Strava may have challenged us; cleared only by a confirmation in the app.
 */
@Serdeable
public record Block(String reason, Instant since) {
}
