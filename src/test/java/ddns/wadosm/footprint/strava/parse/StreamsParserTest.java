package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static ddns.wadosm.footprint.RawResponses.RIDE_ID;
import static ddns.wadosm.footprint.RawResponses.RUN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StreamsParserTest {

    private static final int RUN_POINTS = 3659;
    private static final int HIDDEN_RUN_START_POINTS = 1;
    private final StreamsParser parser = new StreamsParser(ObjectMapper.getDefault());

    @Test
    void reads_route_privacy_and_series_of_the_captured_run() {
        ActivityStreams streams = parser.parse(RUN_ID, Optional.of(RawResponses.latlngStreams("run", RUN_ID)),
                RawResponses.otherStreams("run", RUN_ID));

        assertThat(streams.latitude()).hasSize(RUN_POINTS);
        assertThat(streams.longitude()).hasSize(RUN_POINTS);
        assertThat(streams.time()).hasSize(RUN_POINTS).endsWith(3761);
        assertThat(streams.distance()).endsWith(9807.2);
        assertThat(streams.altitude()).hasSize(RUN_POINTS);
        assertThat(streams.cadence()).hasSize(RUN_POINTS);
        assertThat(streams.heartRate()).as("no HR in the capture: the series is absent").isEmpty();
        assertThat(streams.hidden()).hasSize(RUN_POINTS).startsWith(true).endsWith(true).contains(false);
        assertThat(streams.hidden().subList(HIDDEN_RUN_START_POINTS, RUN_POINTS / 2)).contains(false);
    }

    @Test
    void ride_without_cadence_has_an_empty_cadence_series() {
        ActivityStreams streams = parser.parse(RIDE_ID, Optional.of(RawResponses.latlngStreams("ride", RIDE_ID)),
                RawResponses.otherStreams("ride", RIDE_ID));

        assertThat(streams.cadence()).isEmpty();
        assertThat(streams.latitude()).hasSameSizeAs(streams.time());
    }

    @Test
    void heart_rate_is_read_when_present() {
        String withHeartRate = "{\"time\":[0,1],\"distance\":[0.0,2.5],\"heartrate\":[120,125]}";

        assertThat(parser.parse(1, Optional.empty(), withHeartRate).heartRate()).containsExactly(120, 125);
    }

    @Test
    void unknown_privacy_value_is_not_guessed() {
        String route = "{\"latlng\":[[1.0,2.0]],\"privacy\":[1]}";

        assertThatThrownBy(() -> parser.parse(1, Optional.of(route), "{\"time\":[0],\"distance\":[0.0]}"))
                .isInstanceOf(SchemaMismatchException.class)
                .hasMessageContaining("$.privacy[0]: unexpected value");
    }

    @Test
    void series_of_different_lengths_are_rejected() {
        assertThatThrownBy(() -> parser.parse(1, Optional.of("{\"latlng\":[[1.0,2.0]],\"privacy\":[0]}"), "{\"time\":[0,1],\"distance\":[0.0,1.0]}"))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).containsExactly(
                        "$.latlng: 1 values for 2 points", "$.privacy: 1 values for 2 points"));
    }
}
