package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.strava.ErrorCategory;

import java.net.URI;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Decides what a response means before anything parses it. Based on live observations (docs/research.md §4, §9):
 * a logged-out page is a redirect to /login, a logged-out JSON call is a 401. Anything else unexpected is treated as
 * Strava possibly having noticed us.
 */
final class ResponseClassifier {

    private static final int OK_MIN = 200;
    private static final int OK_MAX = 299;
    private static final int REDIRECT_MIN = 300;
    private static final int REDIRECT_MAX = 399;
    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final int NOT_FOUND = 404;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR_MIN = 500;
    private static final Pattern LOGIN_LOCATION = Pattern.compile("^(https://www\\.strava\\.com)?/login([?#].*)?$");

    private ResponseClassifier() {
    }

    static Optional<Rejection> classify(StravaResponse response, ExpectedContent expected) {
        int status = response.status();
        if (status >= OK_MIN && status <= OK_MAX) {
            return classifyContent(response, expected);
        }
        if (status >= REDIRECT_MIN && status <= REDIRECT_MAX) {
            String location = response.location().orElse("");
            return LOGIN_LOCATION.matcher(location).matches()
                    ? rejection(ErrorCategory.SESSION_EXPIRED, "Redirected to the login page (" + status + ")")
                    : rejection(ErrorCategory.CHALLENGED, "Unexpected redirect " + status + " to " + withoutQuery(location));
        }
        return switch (status) {
            case UNAUTHORIZED -> rejection(ErrorCategory.SESSION_EXPIRED, "Strava answered 401 Unauthorized");
            case FORBIDDEN -> rejection(ErrorCategory.CHALLENGED, "Strava answered 403 Forbidden");
            case TOO_MANY_REQUESTS -> rejection(ErrorCategory.RATE_LIMITED, "Strava answered 429 Too Many Requests");
            case NOT_FOUND -> rejection(ErrorCategory.UNEXPECTED, "Strava answered 404 Not Found");
            default -> status >= SERVER_ERROR_MIN
                    ? rejection(ErrorCategory.NETWORK, "Strava server error " + status)
                    : rejection(ErrorCategory.UNEXPECTED, "Unexpected status " + status);
        };
    }

    private static Optional<Rejection> classifyContent(StravaResponse response, ExpectedContent expected) {
        String contentType = response.contentType().orElse("");
        if (expected.matches(contentType)) {
            return Optional.empty();
        }
        // A page where data was expected is what an interstitial (captcha, consent wall, block page) looks like
        if (expected == ExpectedContent.JSON && ExpectedContent.HTML_PAGE.matches(contentType)) {
            return rejection(ErrorCategory.CHALLENGED, "Got an HTML page where JSON was expected");
        }
        return rejection(ErrorCategory.SCHEMA_CHANGED, "Expected " + expected.contentType() + " but got '" + contentType + "'");
    }

    private static String withoutQuery(String location) {
        try {
            URI uri = URI.create(location);
            return Optional.ofNullable(uri.getHost()).map(host -> host + uri.getPath()).orElse(uri.getPath());
        } catch (IllegalArgumentException e) {
            return "an invalid address";
        }
    }

    private static Optional<Rejection> rejection(ErrorCategory category, String reason) {
        return Optional.of(new Rejection(category, reason));
    }

    record Rejection(ErrorCategory category, String reason) {
    }
}
