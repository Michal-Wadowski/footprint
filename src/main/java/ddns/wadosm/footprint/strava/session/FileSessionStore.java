package ddns.wadosm.footprint.strava.session;

import ddns.wadosm.footprint.FootprintProperties;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;

/**
 * The session lives in a file of its own (mode 600) rather than in the database, so a database dump or backup never
 * carries account access.
 */
@Slf4j
@Singleton
public class FileSessionStore implements SessionStore {

    private static final String OWNER_ONLY_PERMISSIONS = "rw-------";
    private static final String TEMP_SUFFIX = ".tmp";

    private final ObjectMapper objectMapper;
    private final Path sessionFile;

    public FileSessionStore(ObjectMapper objectMapper, FootprintProperties properties) {
        this(objectMapper, Path.of(properties.sessionFile()));
    }

    FileSessionStore(ObjectMapper objectMapper, Path sessionFile) {
        this.objectMapper = objectMapper;
        this.sessionFile = sessionFile;
    }

    @Override
    public Optional<StravaSession> load() {
        if (Files.notExists(sessionFile)) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(Files.readAllBytes(sessionFile), StravaSession.class));
        } catch (IOException e) {
            // The exception may quote file content, so only its type is logged
            log.warn("Ignoring unreadable session file {} ({})", sessionFile, e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    // Written to a temp file and moved, so a concurrent reader never sees a half-written session
    @Override
    public synchronized void save(StravaSession session) {
        try {
            Files.createDirectories(sessionFile.toAbsolutePath().getParent());
            Path tempFile = sessionFile.resolveSibling(sessionFile.getFileName() + TEMP_SUFFIX);
            Files.deleteIfExists(tempFile);
            Files.createFile(tempFile);
            restrictToOwner(tempFile);
            Files.write(tempFile, objectMapper.writeValueAsBytes(session));
            Files.move(tempFile, sessionFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save Strava session to " + sessionFile, e);
        }
    }

    // Restricted before the content is written, so the cookies are never readable by others, not even briefly
    private static void restrictToOwner(Path file) throws IOException {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(OWNER_ONLY_PERMISSIONS));
        } catch (UnsupportedOperationException e) {
            log.debug("POSIX permissions not supported for {}", file);
        }
    }
}
