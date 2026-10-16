package ddns.wadosm.footprint.notify;

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MediaType;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Sends a message like {@code slack-msg "text"} does: Slack Web API chat.postMessage with the bot token. Failures are
 * logged, never thrown - a notification must not break a sync.
 */
@Slf4j
@Singleton
public class SlackClient {

    private static final String POST_MESSAGE = "/api/chat.postMessage";
    private static final String BEARER = "Bearer ";

    private final HttpClient client;
    private final SlackProperties properties;

    public SlackClient(@Client(id = "slack") HttpClient client, SlackProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public boolean send(String text) {
        if (!properties.enabled()) {
            log.info("Slack disabled, not sent: {}", text);
            return false;
        }
        Optional<String> token = token();
        if (token.isEmpty()) {
            log.warn("No Slack token in {}, not sent: {}", properties.tokenFile(), text);
            return false;
        }
        try {
            HttpRequest<?> request = HttpRequest.POST(POST_MESSAGE, Map.of("channel", properties.channel(), "text", text))
                    .contentType(MediaType.APPLICATION_JSON_TYPE.toString() + "; charset=utf-8")
                    .header(HttpHeaders.AUTHORIZATION, BEARER + token.get());
            SlackResponse response = client.toBlocking().retrieve(request, SlackResponse.class);
            if (!response.ok()) {
                log.warn("Slack refused the message: {}", response.error().orElse("unknown error"));
            }
            return response.ok();
        } catch (RuntimeException e) {
            log.warn("Slack message not sent ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    private Optional<String> token() {
        try {
            return Optional.of(Files.readString(Path.of(properties.tokenFile())).strip()).filter(value -> !value.isEmpty());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    @Serdeable
    record SlackResponse(boolean ok, Optional<String> error) {
    }
}
