package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.activity.ExportedActivity;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class ExportCsvParserTest {

    private static final String CSV = RawResponses.read("export/activities.csv");
    private final ExportCsvParser parser = new ExportCsvParser();

    @Test
    void reads_every_captured_row_with_raw_values_in_utc() {
        List<ExportedActivity> activities = parser.parse(CSV);

        assertThat(activities).extracting(ExportedActivity::id, ExportedActivity::sportType).containsExactly(
                tuple(20610717098L, "Run"), tuple(20596922729L, "Walk"), tuple(20104909900L, "Ride"), tuple(19361119663L, "Hike"),
                tuple(5679278302L, "Canoeing"));
        ExportedActivity run = activities.getFirst();
        assertThat(run).isEqualTo(new ExportedActivity(20610717098L, Instant.parse("2026-10-16T15:25:20Z"), "Popołudniowy bieg", "Run",
                "Opis testowy z przecinkiem, \"cudzysłowem\"\ni nową linią", "activities/20610717098.gpx", 3761, 3554, 9807.2,
                Optional.of(4.3), false, Optional.empty(), Optional.empty()));
    }

    @Test
    void each_row_is_kept_as_a_csv_of_its_own_that_parses_back() {
        ExportCsvParser.ParsedRow first = parser.parseRows(CSV).getFirst();

        assertThat(parser.parse(first.csv())).containsExactly(first.activity());
    }

    @Test
    void another_layout_is_refused_with_every_differing_column() {
        String english = CSV.replaceFirst("Identyfikator aktywności", "Activity ID").replaceFirst("Data aktywności", "Activity Date");

        assertThatThrownBy(() -> parser.parse(english))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).containsExactly(
                        "column 0: expected 'Identyfikator aktywności', found 'Activity ID'",
                        "column 1: expected 'Data aktywności', found 'Activity Date'"));
    }

    @Test
    void unknown_activity_type_is_refused_by_name() {
        String yoga = CSV.replace(",Kanadyjka,", ",Joga,");

        assertThatThrownBy(() -> parser.parse(yoga)).hasMessageContaining("unknown activity type 'Joga'");
    }

    @Test
    void unexpected_date_is_refused() {
        String english = CSV.replace("\"16 paź 2026, 15:25:20\"", "\"Oct 16, 2026, 3:25:20 PM\"");

        assertThatThrownBy(() -> parser.parse(english)).hasMessageContaining("row 1: unexpected date");
    }
}
