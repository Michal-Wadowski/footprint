package ddns.wadosm.footprint.calories;

import io.micronaut.serde.annotation.Serdeable;

import java.time.LocalDate;

/**
 * Weight measured on a date; it applies from that date until the next entry.
 */
@Serdeable
public record WeightEntry(LocalDate date, double kg) {
}
