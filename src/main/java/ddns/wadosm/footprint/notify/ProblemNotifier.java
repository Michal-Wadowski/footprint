package ddns.wadosm.footprint.notify;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.store.StateStore;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.session.Redactor;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Deduplicated problem notifications: one message when a problem starts, at most one reminder a day while it lasts,
 * one message when syncing works again. State is stored, so a restart does not repeat a message.
 */
@Singleton
@RequiredArgsConstructor
public class ProblemNotifier {

    static final String KEY = "notifications";
    static final Duration REMINDER_INTERVAL = Duration.ofDays(1);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d.MM HH:mm");

    private final SlackClient slack;
    private final StateStore stateStore;
    private final Redactor redactor;
    private final FootprintProperties properties;
    private final Clock clock;

    public void problem(ErrorCategory category, String description) {
        Instant now = clock.instant();
        Optional<ActiveProblem> active = state().active();
        if (active.filter(problem -> problem.category() == category).isEmpty()) {
            send("🔴 Footprint: " + label(category) + " — " + description + "\n" + link(category));
            save(new ActiveProblem(category, now, now));
        } else if (!now.isBefore(active.get().lastNotifiedAt().plus(REMINDER_INTERVAL))) {
            send("⏰ Footprint: nadal " + label(category) + " (od " + format(active.get().since()) + ") — " + description + "\n"
                    + link(category));
            save(new ActiveProblem(category, active.get().since(), now));
        }
    }

    public void recovered() {
        state().active().ifPresent(problem -> {
            send("✅ Footprint: synchronizacja znowu działa (problem „" + label(problem.category()) + "” od " + format(problem.since()) + ")\n"
                    + properties.appUrl());
            stateStore.put(KEY, new NotificationState(Optional.empty()));
        });
    }

    private void send(String text) {
        slack.send(redactor.redact(text));
    }

    private NotificationState state() {
        return stateStore.get(KEY, NotificationState.class).orElseGet(() -> new NotificationState(Optional.empty()));
    }

    private void save(ActiveProblem problem) {
        stateStore.put(KEY, new NotificationState(Optional.of(problem)));
    }

    private String link(ErrorCategory category) {
        return properties.appUrl() + (category == ErrorCategory.SESSION_EXPIRED ? "#session" : "#status");
    }

    private String format(Instant at) {
        return WHEN.format(at.atZone(Optional.ofNullable(properties.zone()).orElse(ZoneId.systemDefault())));
    }

    static String label(ErrorCategory category) {
        return switch (category) {
            case SESSION_EXPIRED -> "sesja Strava wygasła";
            case CHALLENGED -> "Strava mogła zablokować dostęp — synchronizacja wstrzymana do potwierdzenia";
            case RATE_LIMITED -> "Strava ogranicza liczbę zapytań";
            case SCHEMA_CHANGED -> "zmienił się format odpowiedzi Stravy";
            case NETWORK -> "powtarzające się błędy sieci";
            case UNEXPECTED -> "nieoczekiwany błąd";
        };
    }

    @Serdeable
    public record NotificationState(Optional<ActiveProblem> active) {
    }

    @Serdeable
    public record ActiveProblem(ErrorCategory category, Instant since, Instant lastNotifiedAt) {
    }
}
