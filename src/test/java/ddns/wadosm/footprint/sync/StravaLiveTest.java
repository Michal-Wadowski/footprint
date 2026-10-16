package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.strava.http.StravaClient;
import ddns.wadosm.footprint.strava.http.StravaRun;
import ddns.wadosm.footprint.strava.parse.ActivityListPage;
import ddns.wadosm.footprint.strava.parse.ActivityListParser;
import ddns.wadosm.footprint.strava.parse.LoggedInPage;
import ddns.wadosm.footprint.strava.parse.LoggedInPageParser;
import ddns.wadosm.footprint.strava.session.SessionStore;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Two real requests (My Activities page and list page 1) through the app's HTTP client, with the session in
 * .footprint/session.json. Excluded from normal builds; run by hand: ./mvnw test -Dtest=StravaLiveTest -Dtest.excludedGroups=
 * with MICRONAUT_ENVIRONMENTS=local and MICRONAUT_CONFIG_FILES=.footprint/secrets.yml.
 */
@Slf4j
@Tag("live")
@MicronautTest
class StravaLiveTest {

    @Inject
    StravaClient stravaClient;
    @Inject
    SessionStore sessionStore;
    @Inject
    LoggedInPageParser loggedInPageParser;
    @Inject
    ActivityListParser listParser;

    @Test
    void session_replays_like_the_browser() {
        assumeTrue(sessionStore.load().isPresent(), "no session in .footprint/session.json");
        StravaRun run = stravaClient.openRun();

        LoggedInPage training = loggedInPageParser.parse("training page", run.page(StravaPaths.TRAINING, StravaPaths.DASHBOARD));
        ActivityListPage page = listParser.parse(run.json(StravaPaths.list(UUID.randomUUID(), 1, 0), StravaPaths.TRAINING_URL,
                training.csrfToken()));

        log.info("Logged in as {}, {} activities in total, newest {}", training.athleteId(), page.total(), page.activities().getFirst().id());
        assertThat(page.activities()).isNotEmpty();
        assertThat(run.requests()).isEqualTo(2);
    }
}
