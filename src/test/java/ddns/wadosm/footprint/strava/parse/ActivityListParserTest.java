package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityListParserTest {

    private static final String PAGE_1 = RawResponses.read("strava/training-activities-page-1.json");
    private static final int TWO_HOURS = 7200;
    private final ActivityListParser parser = new ActivityListParser(ObjectMapper.getDefault());

    @Test
    void reads_the_captured_first_page() {
        ActivityListPage page = parser.parse(PAGE_1);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.perPage()).isEqualTo(20);
        assertThat(page.total()).isEqualTo(1247);
        assertThat(page.activities()).hasSize(20);
        assertThat(page.activities().getFirst()).isEqualTo(new ListedActivity(RawResponses.RUN_ID, "Popołudniowy bieg", "", "Run",
                Instant.parse("2026-10-16T15:25:20Z"), TWO_HOURS, 9807.2, 3554, 3761, Optional.of(4.28947), true, false, false, false,
                "everyone"));
    }

    @Test
    void every_mismatch_is_reported_with_its_path() {
        String broken = PAGE_1.replaceFirst("\"distance_raw\":9807.2", "\"distance_raw\":\"9.8 km\"")
                .replaceFirst("\"sport_type\":\"Run\"", "\"type\":\"Run\"")
                .replace("\"total\":1247", "\"count\":1247");

        assertThatThrownBy(() -> parser.parse(broken))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).containsExactly(
                        "$.total: missing",
                        "$.models[0].sport_type: missing",
                        "$.models[0].distance_raw: expected a number"));
    }

    @Test
    void html_instead_of_json_is_a_mismatch() {
        assertThatThrownBy(() -> parser.parse("<html></html>")).isInstanceOf(SchemaMismatchException.class).hasMessageContaining("not valid JSON");
    }

    @Test
    void unknown_start_time_format_is_a_mismatch() {
        String otherFormat = PAGE_1.replaceFirst("2026-10-16T15:25:20\\+0000", "16/10/2026 15:25");

        assertThatThrownBy(() -> parser.parse(otherFormat)).hasMessageContaining("$.models[0].start_time: unexpected format");
    }
}
