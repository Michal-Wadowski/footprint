package ddns.wadosm.footprint.strava.session;

import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class FileSessionStoreTest {

    private static final StravaSession SESSION = new StravaSession(new Cookies(Map.of("_strava4_session", "value1234567")),
            "UA", "en-US", Instant.parse("2026-10-16T20:00:00Z"), Optional.of(Instant.parse("2026-10-16T21:00:00Z")));

    @TempDir
    Path directory;

    @Test
    void saved_session_is_loaded_back_and_readable_only_by_owner() throws IOException {
        Path file = directory.resolve("nested/session.json");
        FileSessionStore store = new FileSessionStore(ObjectMapper.getDefault(), file);

        store.save(SESSION);

        assertThat(store.load()).contains(SESSION);
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
    }

    @Test
    void missing_or_unreadable_file_means_no_session() throws IOException {
        Path file = directory.resolve("session.json");
        FileSessionStore store = new FileSessionStore(ObjectMapper.getDefault(), file);
        assertThat(store.load()).isEmpty();

        Files.writeString(file, "{not json");

        assertThat(store.load()).isEmpty();
    }
}
