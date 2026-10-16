package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import ddns.wadosm.footprint.strava.http.ResponseClassifier.Rejection;
import ddns.wadosm.footprint.strava.session.Cookies;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import ddns.wadosm.footprint.strava.session.StravaSession;
import io.micronaut.http.MutableHttpRequest;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Function;
import java.util.random.RandomGenerator;

/**
 * One sync run's conversation with Strava: strictly sequential, a random pause before every request but the first,
 * a hard cap on requests, retries with backoff for 429 and 5xx, and cookie updates kept only from accepted responses
 * (a logged-out answer sets a fresh anonymous session cookie, which must not replace the real one). Not thread-safe.
 */
@Slf4j
public class StravaRun {

    private static final int BACKOFF_BASE = 2;

    private final StravaHttp http;
    private final SessionStore sessionStore;
    private final OutboundPolicy policy;
    private final FailedResponseSink failedResponses;
    private final Redactor redactor;
    private final Sleeper sleeper;
    private final RandomGenerator random;
    private final Clock clock;
    private final FootprintProperties.Throttle throttle;
    private StravaSession session;
    private int requests;

    StravaRun(StravaHttp http, SessionStore sessionStore, OutboundPolicy policy, FailedResponseSink failedResponses, Redactor redactor,
              Sleeper sleeper, RandomGenerator random, Clock clock, FootprintProperties.Throttle throttle, StravaSession session) {
        this.http = http;
        this.sessionStore = sessionStore;
        this.policy = policy;
        this.failedResponses = failedResponses;
        this.redactor = redactor;
        this.sleeper = sleeper;
        this.random = random;
        this.clock = clock;
        this.throttle = throttle;
        this.session = session;
    }

    /**
     * Navigates to a page, as following a link would.
     */
    public String page(String pathAndQuery, String referer) {
        return send(pathAndQuery, current -> StravaRequests.page(pathAndQuery, referer, current), ExpectedContent.HTML_PAGE);
    }

    /**
     * A JSON call made by a page's script, with the CSRF token of that page.
     */
    public String json(String pathAndQuery, String referer, String csrfToken) {
        redactor.remember(csrfToken);
        return send(pathAndQuery, current -> StravaRequests.xhr(pathAndQuery, referer, csrfToken, current), ExpectedContent.JSON);
    }

    public int requests() {
        return requests;
    }

    /**
     * Records that Strava accepted the session, once the whole run succeeded.
     */
    public void finishAccepted() {
        session = session.acceptedAt(clock.instant());
        sessionStore.save(session);
    }

    private String send(String pathAndQuery, Function<StravaSession, MutableHttpRequest<?>> request, ExpectedContent expected) {
        String name = pathOf(pathAndQuery);
        int serverErrors = 0;
        boolean rateLimited = false;
        while (true) {
            Optional<StravaResponse> response = attempt(name, request);
            Optional<Rejection> rejection = response
                    .map(answer -> ResponseClassifier.classify(answer, expected))
                    .orElseGet(() -> Optional.of(new Rejection(ErrorCategory.NETWORK, "No response from Strava")));
            if (rejection.isEmpty()) {
                StravaResponse accepted = response.orElseThrow();
                keepCookies(accepted);
                return accepted.body();
            }
            Rejection reason = rejection.get();
            if (reason.category() == ErrorCategory.RATE_LIMITED && !rateLimited) {
                rateLimited = true;
                Duration wait = response.flatMap(StravaResponse::retryAfter).flatMap(StravaRun::seconds).orElse(throttle.rateLimitBackoff());
                log.warn("{}: rate limited, waiting {} before the only retry", name, wait);
                sleeper.sleep(wait);
                continue;
            }
            if (reason.category() == ErrorCategory.RATE_LIMITED) {
                throw fail(name, response, new Rejection(ErrorCategory.CHALLENGED, "Rate limited again after waiting"));
            }
            if (reason.category() == ErrorCategory.NETWORK && ++serverErrors < throttle.maxServerErrorAttempts()) {
                Duration wait = throttle.serverErrorBackoff().multipliedBy((long) Math.pow(BACKOFF_BASE, serverErrors - 1));
                log.warn("{}: {}, retrying in {}", name, reason.reason(), wait);
                sleeper.sleep(wait);
                continue;
            }
            throw fail(name, response, reason);
        }
    }

    // Empty when the transport failed before any response arrived
    private Optional<StravaResponse> attempt(String name, Function<StravaSession, MutableHttpRequest<?>> request) {
        policy.refusal().ifPresent(reason -> {
            throw new OutboundRefusedException(reason);
        });
        if (requests >= throttle.maxRequestsPerRun()) {
            throw new StravaException(ErrorCategory.UNEXPECTED, "Request cap of " + throttle.maxRequestsPerRun() + " per run reached before " + name);
        }
        if (requests > 0) {
            sleeper.sleep(randomDelay());
        }
        requests++;
        try {
            StravaResponse response = http.send(request.apply(session));
            log.debug("GET {} -> {}", name, response.status());
            return Optional.of(response);
        } catch (StravaException e) {
            log.warn("GET {} failed: {}", name, e.getMessage());
            return Optional.empty();
        }
    }

    private void keepCookies(StravaResponse response) {
        Cookies updated = session.cookies().with(response.setCookies());
        if (!updated.equals(session.cookies())) {
            log.info("Strava updated cookies {}", updated.names());
            session = session.withCookies(updated);
            sessionStore.save(session);
        }
    }

    private StravaException fail(String name, Optional<StravaResponse> response, Rejection rejection) {
        response.ifPresent(answer -> failedResponses.keep(name, rejection.reason(), answer.status(), answer.contentType().orElse(""),
                redactor.redact(answer.body(), session)));
        return new StravaException(rejection.category(), name + ": " + rejection.reason());
    }

    private Duration randomDelay() {
        long min = throttle.minDelay().toMillis();
        long max = throttle.maxDelay().toMillis();
        return Duration.ofMillis(max > min ? random.nextLong(min, max + 1) : min);
    }

    private static Optional<Duration> seconds(String retryAfter) {
        try {
            return Optional.of(Duration.ofSeconds(Long.parseLong(retryAfter.strip())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String pathOf(String pathAndQuery) {
        return URI.create(pathAndQuery).getPath();
    }
}
