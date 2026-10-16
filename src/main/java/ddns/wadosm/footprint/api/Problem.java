package ddns.wadosm.footprint.api;

import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * Body of a 4xx answer, messages in Polish for the app to show as they are.
 */
@Serdeable
public record Problem(String message, List<String> details) {

    static Problem of(String message) {
        return new Problem(message, List.of());
    }
}
