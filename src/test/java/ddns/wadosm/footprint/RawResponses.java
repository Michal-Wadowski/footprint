package ddns.wadosm.footprint;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Anonymised Strava responses and export files captured 2026-10-16, see src/test/resources/raw-responses/README.md.
 */
public final class RawResponses {

    public static final long ATHLETE_ID = 82817124L;
    public static final long WALK_ID = 20202853836L;
    public static final long RIDE_ID = 19910568199L;
    public static final long RUN_ID = 20610717098L;
    private static final String RAW_RESPONSES_DIR = "/raw-responses/";

    private RawResponses() {
    }

    public static String read(String path) {
        return Optional.ofNullable(RawResponses.class.getResourceAsStream(RAW_RESPONSES_DIR + path))
                .map(RawResponses::readFully)
                .orElseThrow(() -> new IllegalArgumentException("No raw response " + path));
    }

    public static String activityPage(String kind, long id) {
        return read("strava/activity-" + kind + "-" + id + ".html");
    }

    public static String latlngStreams(String kind, long id) {
        return read("strava/streams-" + kind + "-" + id + "-latlng.json");
    }

    public static String otherStreams(String kind, long id) {
        return read("strava/streams-" + kind + "-" + id + "-other.json");
    }

    private static String readFully(InputStream input) {
        try (input) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
