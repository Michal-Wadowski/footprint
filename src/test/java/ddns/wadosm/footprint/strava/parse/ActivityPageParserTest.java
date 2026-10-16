package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static ddns.wadosm.footprint.RawResponses.RIDE_ID;
import static ddns.wadosm.footprint.RawResponses.RUN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityPageParserTest {

    private final ActivityPageParser parser = new ActivityPageParser(
            new LoggedInPageParser(ObjectMapper.getDefault(), RawResponses.ATHLETE_ID), ObjectMapper.getDefault());

    @ParameterizedTest
    @CsvSource({"walk, 20202853836, Walk", "ride, 19910568199, Ride", "run, 20610717098, Run"})
    void reads_common_markers_of_every_captured_layout(String kind, long id, String sportType) {
        ActivityPage page = parser.parse(id, RawResponses.activityPage(kind, id));

        assertThat(page.activityId()).isEqualTo(id);
        assertThat(page.sportType()).isEqualTo(sportType);
        assertThat(page.hasStreams()).isTrue();
        assertThat(page.privacyZones()).isZero();
        assertThat(page.loggedIn().csrfToken()).isEqualTo("TEST-CSRF-TOKEN");
    }

    @Test
    void page_of_another_activity_is_rejected() {
        assertThatThrownBy(() -> parser.parse(RUN_ID, RawResponses.activityPage("ride", RIDE_ID)))
                .isInstanceOf(SchemaMismatchException.class)
                .hasMessageContaining("PageView is for activity " + RIDE_ID);
    }

    @Test
    void all_missing_markers_are_listed() {
        String stripped = RawResponses.activityPage("run", RUN_ID)
                .replaceAll("PageView\\(", "View(")
                .replace(".hasStreams(", ".streams(")
                .replace("var privacyZones", "var zones");

        assertThatThrownBy(() -> parser.parse(RUN_ID, stripped))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).containsExactly(
                        "no PageView(id, type) script", "no hasStreams(...) call", "no readable privacyZones array"));
    }
}
