package ddns.wadosm.footprint.notify;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.store.InMemoryStateStore;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProblemNotifierTest {

    private static final Instant START = Instant.parse("2026-10-17T08:00:00Z");
    private static final String APP = "http://192.168.0.52/footprint/";

    @Mock
    SlackClient slack;
    @Mock
    SessionStore sessionStore;
    @Mock
    Clock clock;

    private ProblemNotifier notifier;

    @BeforeEach
    void setUp() {
        lenient().when(sessionStore.load()).thenReturn(Optional.empty());
        FootprintProperties properties = new FootprintProperties(1, "s", "i", APP, ZoneId.of("Europe/Warsaw"), null);
        notifier = new ProblemNotifier(slack, new InMemoryStateStore(), new Redactor(sessionStore), properties, clock);
    }

    @Test
    void one_message_when_a_problem_starts_with_a_link_to_the_session_page() {
        when(clock.instant()).thenReturn(START, START.plusSeconds(60));

        notifier.problem(ErrorCategory.SESSION_EXPIRED, "Redirected to the login page (301)");
        notifier.problem(ErrorCategory.SESSION_EXPIRED, "Redirected to the login page (301)");

        ArgumentCaptor<String> message = ArgumentCaptor.captor();
        verify(slack, times(1)).send(message.capture());
        assertThat(message.getValue()).contains("sesja Strava wygasła", "Redirected to the login page", APP + "#session");
    }

    @Test
    void reminder_at_most_once_a_day_while_it_lasts() {
        when(clock.instant()).thenReturn(START, START.plus(Duration.ofHours(23)), START.plus(Duration.ofHours(24)),
                START.plus(Duration.ofHours(30)));

        for (int run = 0; run < 4; run++) {
            notifier.problem(ErrorCategory.SCHEMA_CHANGED, "training_activities changed: $.total: missing");
        }

        ArgumentCaptor<String> messages = ArgumentCaptor.captor();
        verify(slack, times(2)).send(messages.capture());
        assertThat(messages.getAllValues().get(1)).startsWith("⏰ Footprint: nadal").contains("od 17.10 10:00", APP + "#status");
    }

    @Test
    void recovery_is_announced_once_and_only_after_a_problem() {
        when(clock.instant()).thenReturn(START);

        notifier.recovered();
        verify(slack, never()).send(anyString());

        notifier.problem(ErrorCategory.CHALLENGED, "403");
        notifier.recovered();
        notifier.recovered();

        ArgumentCaptor<String> messages = ArgumentCaptor.captor();
        verify(slack, times(2)).send(messages.capture());
        assertThat(messages.getAllValues().get(1)).startsWith("✅ Footprint: synchronizacja znowu działa");
    }

    @Test
    void a_different_problem_gets_its_own_first_message() {
        when(clock.instant()).thenReturn(START);

        notifier.problem(ErrorCategory.NETWORK, "timeout");
        notifier.problem(ErrorCategory.SESSION_EXPIRED, "401");

        verify(slack, times(2)).send(anyString());
    }

    @Test
    void secrets_never_reach_slack() {
        when(clock.instant()).thenReturn(START);

        notifier.problem(ErrorCategory.UNEXPECTED, "failed: Cookie: _strava4_session=abc123456789");

        ArgumentCaptor<String> message = ArgumentCaptor.captor();
        verify(slack).send(message.capture());
        assertThat(message.getValue()).doesNotContain("abc123456789");
    }
}
