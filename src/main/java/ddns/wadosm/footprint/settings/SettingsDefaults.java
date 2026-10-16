package ddns.wadosm.footprint.settings;

import io.micronaut.context.annotation.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings used until they are changed in the app.
 */
@ConfigurationProperties("footprint.defaults")
public record SettingsDefaults(Duration syncInterval, Duration syncJitter) {
}
