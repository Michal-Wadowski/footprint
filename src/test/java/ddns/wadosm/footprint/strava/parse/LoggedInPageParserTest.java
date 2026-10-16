package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import ddns.wadosm.footprint.strava.StravaException;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoggedInPageParserTest {

    private static final String TRAINING_PAGE = RawResponses.read("strava/training-page.html");
    private final LoggedInPageParser parser = new LoggedInPageParser(ObjectMapper.getDefault(), RawResponses.ATHLETE_ID);

    @Test
    void reads_athlete_and_csrf_token_of_the_captured_page() {
        LoggedInPage page = parser.parse("training page", TRAINING_PAGE);

        assertThat(page).isEqualTo(new LoggedInPage(RawResponses.ATHLETE_ID, "TEST-CSRF-TOKEN"));
    }

    @Test
    void logged_out_page_means_expired_session() {
        String loggedOut = TRAINING_PAGE.replace("\"logged_in\":true", "\"logged_in\":false");

        assertThatThrownBy(() -> parser.parse("training page", loggedOut))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.SESSION_EXPIRED));
    }

    @Test
    void another_athlete_is_a_challenge() {
        LoggedInPageParser otherAthlete = new LoggedInPageParser(ObjectMapper.getDefault(), 1L);

        assertThatThrownBy(() -> otherAthlete.parse("training page", TRAINING_PAGE))
                .isInstanceOfSatisfying(StravaException.class, e -> assertThat(e.getCategory()).isEqualTo(ErrorCategory.CHALLENGED));
    }

    @Test
    void page_without_markers_is_a_schema_change() {
        assertThatThrownBy(() -> parser.parse("training page", "<html><body>Something else</body></html>"))
                .isInstanceOf(SchemaMismatchException.class)
                .hasMessageContaining("no CurrentAthlete script");
    }

    @Test
    void missing_csrf_token_is_reported() {
        String withoutToken = TRAINING_PAGE.replace("name=\"csrf-token\"", "name=\"other\"");

        assertThatThrownBy(() -> parser.parse("training page", withoutToken))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).containsExactly("meta csrf-token: missing"));
    }
}
