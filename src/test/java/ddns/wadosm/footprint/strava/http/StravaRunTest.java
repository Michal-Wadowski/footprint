package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import ddns.wadosm.footprint.strava.session.Cookies;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import ddns.wadosm.footprint.strava.session.StravaSession;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.MutableHttpRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StravaRunTest {

    private static final Instant NOW = Instant.parse("2026-10-16T21:00:00Z");
    private static final Duration MIN_DELAY = Duration.ofSeconds(3);
    private static final Duration MAX_DELAY = Duration.ofSeconds(8);
    private static final Duration SERVER_ERROR_BACKOFF = Duration.ofSeconds(10);
    private static final Duration RATE_LIMIT_BACKOFF = Duration.ofSeconds(60);
    private static final int MAX_REQUESTS = 3;
    private static final FootprintProperties.Throttle THROTTLE = new FootprintProperties.Throttle(MIN_DELAY, MAX_DELAY, MAX_REQUESTS, 3, 5, 3,
            SERVER_ERROR_BACKOFF, RATE_LIMIT_BACKOFF);
    private static final StravaSession SESSION = new StravaSession(new Cookies(Map.of("_strava4_session", "realsessionvalue")),
            "Firefox/146", "pl", Instant.EPOCH, Optional.empty());
    private static final String HTML = "text/html; charset=utf-8";
    private static final String JSON = "application/json; charset=utf-8";

    @Mock
    StravaHttp http;
    @Mock
    SessionStore sessionStore;
    @Mock
    OutboundPolicy policy;
    @Mock
    FailedResponseSink failedResponses;
    @Mock
    Sleeper sleeper;
    @Mock
    RandomGenerator random;

    private StravaRun run;

    @BeforeEach
    void setUp() {
        run = new StravaRun(http, sessionStore, policy, failedResponses, new Redactor(sessionStore), sleeper, random,
                Clock.fixed(NOW, ZoneOffset.UTC), THROTTLE, SESSION);
    }

    @Test
    void page_is_requested_with_browser_headers_and_cookies() {
        when(http.send(any())).thenReturn(response(200, HTML, "<html>ok</html>"));

        assertThat(run.page("/athlete/training", "https://www.strava.com/dashboard")).isEqualTo("<html>ok</html>");

        ArgumentCaptor<MutableHttpRequest<?>> request = ArgumentCaptor.captor();
        verify(http).send(request.capture());
        HttpHeaders headers = request.getValue().getHeaders();
        assertThat(headers.get(HttpHeaders.COOKIE)).isEqualTo("_strava4_session=realsessionvalue");
        assertThat(headers.get(HttpHeaders.USER_AGENT)).isEqualTo("Firefox/146");
        assertThat(headers.get(HttpHeaders.ACCEPT_LANGUAGE)).isEqualTo("pl");
        assertThat(headers.get("Sec-Fetch-Mode")).isEqualTo("navigate");
        verify(sleeper, never()).sleep(any());
    }

    @Test
    void every_request_after_the_first_waits_a_random_delay_within_bounds() {
        when(http.send(any())).thenReturn(response(200, HTML, "page"), response(200, JSON, "{}"));
        when(random.nextLong(MIN_DELAY.toMillis(), MAX_DELAY.toMillis() + 1)).thenReturn(4321L);

        run.page("/athlete/training", "r");
        run.json("/athlete/training_activities", "r", "csrftoken12345");

        verify(sleeper).sleep(Duration.ofMillis(4321));
        ArgumentCaptor<MutableHttpRequest<?>> request = ArgumentCaptor.captor();
        verify(http, times(2)).send(request.capture());
        assertThat(request.getAllValues().get(1).getHeaders().get("X-CSRF-Token")).isEqualTo("csrftoken12345");
        assertThat(run.requests()).isEqualTo(2);
    }

    @Test
    void redirect_to_login_means_expired_session_and_its_anonymous_cookie_is_not_kept() {
        when(http.send(any())).thenReturn(new StravaResponse(301, "", Optional.of(HTML),
                List.of("_strava4_session=anonymous; domain=strava.com"), Optional.of("https://www.strava.com/login"), Optional.empty()));

        assertThatThrownBy(() -> run.page("/athlete/training", "r"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.SESSION_EXPIRED));
        verify(sessionStore, never()).save(any());
    }

    @Test
    void unauthorized_json_call_means_expired_session() {
        when(http.send(any())).thenReturn(response(401, "text/javascript", ""));

        assertThatThrownBy(() -> run.json("/athlete/training_activities", "r", "token1234567"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.SESSION_EXPIRED));
    }

    @Test
    void html_instead_of_json_is_a_challenge_and_the_page_is_kept_redacted() {
        when(http.send(any())).thenReturn(response(200, HTML, "<p>Are you human? realsessionvalue</p>"));

        assertThatThrownBy(() -> run.json("/athlete/training_activities?page=2", "r", "token1234567"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.CHALLENGED));
        verify(failedResponses).keep(eq("/athlete/training_activities"), anyString(), eq(200), eq(HTML),
                eq("<p>Are you human? <redacted></p>"));
    }

    @Test
    void redirect_elsewhere_and_forbidden_are_challenges() {
        when(http.send(any())).thenReturn(
                new StravaResponse(302, "", Optional.empty(), List.of(), Optional.of("https://www.strava.com/challenge?x=1"), Optional.empty()),
                response(403, HTML, "blocked"));

        assertThatThrownBy(() -> run.page("/a", "r")).hasMessageContaining("www.strava.com/challenge")
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.CHALLENGED));
        assertThatThrownBy(() -> run.page("/b", "r"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.CHALLENGED));
    }

    @Test
    void rate_limit_is_retried_once_after_retry_after() {
        when(http.send(any())).thenReturn(
                new StravaResponse(429, "", Optional.empty(), List.of(), Optional.empty(), Optional.of("120")),
                response(200, HTML, "ok"));
        when(random.nextLong(anyLong(), anyLong())).thenReturn(MIN_DELAY.toMillis());

        assertThat(run.page("/a", "r")).isEqualTo("ok");

        verify(sleeper).sleep(Duration.ofSeconds(120));
    }

    @Test
    void second_rate_limit_is_treated_as_a_challenge() {
        when(http.send(any())).thenReturn(response(429, "", ""));
        when(random.nextLong(anyLong(), anyLong())).thenReturn(MIN_DELAY.toMillis());

        assertThatThrownBy(() -> run.page("/a", "r"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.CHALLENGED));
        verify(sleeper).sleep(RATE_LIMIT_BACKOFF);
    }

    @Test
    void server_errors_are_retried_with_exponential_backoff_then_reported_as_network() {
        when(http.send(any())).thenReturn(response(503, HTML, "down"));
        when(random.nextLong(anyLong(), anyLong())).thenReturn(MIN_DELAY.toMillis());

        assertThatThrownBy(() -> run.page("/a", "r"))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.NETWORK));

        var order = inOrder(sleeper);
        order.verify(sleeper).sleep(SERVER_ERROR_BACKOFF);
        order.verify(sleeper).sleep(SERVER_ERROR_BACKOFF.multipliedBy(2));
        verify(http, times(THROTTLE.maxServerErrorAttempts())).send(any());
    }

    @Test
    void transport_failures_are_retried_like_server_errors() {
        when(http.send(any())).thenThrow(new StravaException(ErrorCategory.NETWORK, "timeout")).thenReturn(response(200, HTML, "ok"));
        when(random.nextLong(anyLong(), anyLong())).thenReturn(MIN_DELAY.toMillis());

        assertThat(run.page("/a", "r")).isEqualTo("ok");
    }

    @Test
    void cookies_set_by_an_accepted_response_are_saved() {
        when(http.send(any())).thenReturn(new StravaResponse(200, "ok", Optional.of(HTML),
                List.of("_strava4_session=rotatedvalue; path=/; HttpOnly"), Optional.empty(), Optional.empty()));

        run.page("/a", "r");

        ArgumentCaptor<StravaSession> saved = ArgumentCaptor.captor();
        verify(sessionStore).save(saved.capture());
        assertThat(saved.getValue().cookies().values()).containsEntry("_strava4_session", "rotatedvalue");
    }

    @Test
    void request_cap_stops_the_run() {
        when(http.send(any())).thenReturn(response(200, HTML, "ok"));
        when(random.nextLong(anyLong(), anyLong())).thenReturn(MIN_DELAY.toMillis());
        for (int request = 0; request < MAX_REQUESTS; request++) {
            run.page("/a", "r");
        }

        assertThatThrownBy(() -> run.page("/a", "r")).hasMessageContaining("Request cap");
        verify(http, times(MAX_REQUESTS)).send(any());
    }

    @Test
    void policy_is_asked_before_every_request() {
        when(http.send(any())).thenReturn(response(200, HTML, "ok"));
        when(policy.refusal()).thenReturn(Optional.empty(), Optional.of("Kill switch is on"));

        run.page("/a", "r");

        assertThatThrownBy(() -> run.page("/b", "r")).isInstanceOf(OutboundRefusedException.class).hasMessage("Kill switch is on");
        verify(http, times(1)).send(any());
    }

    @Test
    void finishing_records_when_strava_accepted_the_session() {
        run.finishAccepted();

        verify(sessionStore).save(SESSION.acceptedAt(NOW));
    }

    private static StravaResponse response(int status, String contentType, String body) {
        return new StravaResponse(status, body, Optional.of(contentType), List.of(), Optional.empty(), Optional.empty());
    }
}
