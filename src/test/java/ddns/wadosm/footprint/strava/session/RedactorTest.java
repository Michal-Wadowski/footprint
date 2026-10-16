package ddns.wadosm.footprint.strava.session;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedactorTest {

    private static final StravaSession SESSION = new StravaSession(
            new Cookies(Map.of("_strava4_session", "storedsessionvalue", "sp", "analyticsid12345", "CookieConsent", "-1")),
            "UA", "en", Instant.EPOCH, Optional.empty());

    @Mock
    SessionStore sessionStore;

    @Test
    void removes_known_cookie_values_and_remembered_tokens_anywhere() {
        when(sessionStore.load()).thenReturn(Optional.of(SESSION));
        Redactor redactor = new Redactor(sessionStore);
        redactor.remember("csrftokenvalue987");

        String redacted = redactor.redact("failed with storedsessionvalue, analyticsid12345 and csrftokenvalue987");

        assertThat(redacted).isEqualTo("failed with <redacted>, <redacted> and <redacted>");
    }

    @Test
    void short_values_are_not_treated_as_secrets() {
        assertThat(Redactor.redact("value -1 stays", List.of("-1"))).isEqualTo("value -1 stays");
    }

    @Test
    void patterns_catch_unknown_secrets_in_known_places() {
        String text = """
                Cookie: a=1; b=2
                set-cookie: _strava4_session=freshanonymous; domain=strava.com; path=/
                X-CSRF-Token: unknowntoken
                <meta name="csrf-token" content="pagetoken" />
                var formAuthenticityToken = 'formtoken';
                token xoxb-1234-abcd
                """;

        String redacted = Redactor.redact(text, List.of());

        assertThat(redacted).doesNotContain("a=1", "freshanonymous", "unknowntoken", "pagetoken", "formtoken", "xoxb-1234")
                .contains("domain=strava.com", "name=\"csrf-token\" content=\"<redacted>\"");
    }
}
