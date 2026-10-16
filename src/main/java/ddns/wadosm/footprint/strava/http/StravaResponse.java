package ddns.wadosm.footprint.strava.http;

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpResponse;

import java.util.List;
import java.util.Optional;

public record StravaResponse(int status, String body, Optional<String> contentType, List<String> setCookies,
                             Optional<String> location, Optional<String> retryAfter) {

    static StravaResponse of(HttpResponse<?> response) {
        return new StravaResponse(
                response.code(),
                response.getBody(String.class).orElse(""),
                response.getHeaders().findFirst(HttpHeaders.CONTENT_TYPE),
                response.getHeaders().getAll(HttpHeaders.SET_COOKIE),
                response.getHeaders().findFirst(HttpHeaders.LOCATION),
                response.getHeaders().findFirst(HttpHeaders.RETRY_AFTER));
    }

    @Override
    public String toString() {
        return "StravaResponse[" + status + ", " + contentType.orElse("-") + ", " + body.length() + " chars]";
    }
}
