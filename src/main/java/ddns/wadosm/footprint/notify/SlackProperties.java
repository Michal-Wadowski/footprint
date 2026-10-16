package ddns.wadosm.footprint.notify;

import io.micronaut.context.annotation.ConfigurationProperties;

/**
 * @param tokenFile bot token (xoxb-...), the same the slack-msg tool uses; read on every send, never logged
 */
@ConfigurationProperties("footprint.slack")
public record SlackProperties(boolean enabled, String tokenFile, String channel) {
}
