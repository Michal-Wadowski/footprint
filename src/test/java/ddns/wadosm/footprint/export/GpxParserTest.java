package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.activity.GpxTrack;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GpxParserTest {

    private static final int FIXTURE_POINTS = 40;
    private final GpxParser parser = new GpxParser();

    @Test
    void reads_points_with_elevation_time_and_cadence() {
        GpxTrack track = parser.parse("run", RawResponses.read("export/activities/20610717098.gpx"));

        assertThat(track.latitude()).hasSize(FIXTURE_POINTS);
        assertThat(track.longitude()).hasSize(FIXTURE_POINTS);
        assertThat(track.elevation()).hasSize(FIXTURE_POINTS);
        assertThat(track.time()).hasSize(FIXTURE_POINTS).startsWith(Instant.parse("2026-10-16T15:25:20Z"));
        assertThat(track.cadence()).hasSize(FIXTURE_POINTS);
        assertThat(track.heartRate()).isEmpty();
    }

    @Test
    void heart_rate_extension_is_read() {
        String gpx = """
                <gpx xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
                 <trk><trkseg>
                  <trkpt lat="50.1" lon="20.1"><time>2026-01-01T10:00:00Z</time>
                   <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>131</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
                 </trkseg></trk></gpx>""";

        assertThat(parser.parse("hr", gpx).heartRate()).containsExactly(131);
    }

    @Test
    void entities_are_not_resolved() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><gpx><trk><name>&x;</name></trk></gpx>";

        assertThatThrownBy(() -> parser.parse("evil", xxe)).isInstanceOf(SchemaMismatchException.class);
    }

    @Test
    void broken_file_is_a_mismatch() {
        assertThatThrownBy(() -> parser.parse("broken", "<gpx><trkpt lat=\"x\" lon=\"1\"/></gpx>"))
                .isInstanceOf(SchemaMismatchException.class).hasMessageContaining("unreadable GPX");
    }
}
