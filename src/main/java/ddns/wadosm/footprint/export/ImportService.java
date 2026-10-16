package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.background.BackgroundJob;
import ddns.wadosm.footprint.export.ExportImporter.ImportReport;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Imports a ZIP from the import directory in the background (about a minute for the full history). Only plain file
 * names of ZIPs in that directory are accepted.
 */
@Slf4j
@Singleton
public class ImportService {

    private static final String ZIP = ".zip";

    private final ExportImporter importer;
    private final Path importDir;
    private final BackgroundJob<ImportResult> job;

    public ImportService(ExportImporter importer, FootprintProperties properties, Clock clock) {
        this.importer = importer;
        this.importDir = Path.of(properties.importDir()).toAbsolutePath().normalize();
        this.job = new BackgroundJob<>("import", clock);
    }

    public List<ImportFile> files() {
        if (Files.notExists(importDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(importDir)) {
            return files.filter(file -> file.getFileName().toString().endsWith(ZIP) && Files.isRegularFile(file))
                    .map(file -> new ImportFile(file.getFileName().toString(), size(file)))
                    .sorted(Comparator.comparing(ImportFile::name))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + importDir, e);
        }
    }

    public BackgroundJob.Status<ImportResult> status() {
        return job.status();
    }

    /**
     * @param deleteAfter delete the ZIP once imported (raw payloads keep everything needed to reparse)
     * @return false while another import runs
     * @throws IllegalArgumentException for a name that is not a ZIP in the import directory
     */
    public boolean start(String fileName, boolean deleteAfter) {
        Path zip = importDir.resolve(fileName).normalize();
        if (!importDir.equals(zip.getParent()) || !fileName.endsWith(ZIP) || !Files.isRegularFile(zip)) {
            throw new IllegalArgumentException("Nie ma takiego pliku ZIP w katalogu importu: " + fileName);
        }
        return job.start(fileName, progress -> run(zip, deleteAfter, progress));
    }

    private ImportResult run(Path zip, boolean deleteAfter, BackgroundJob.Progress progress) {
        ImportReport report = importer.importZip(zip, rowsDone -> progress.done(rowsDone), rows -> progress.total(2 * rows));
        if (deleteAfter) {
            try {
                Files.delete(zip);
                log.info("Deleted {} after the import", zip.getFileName());
            } catch (IOException e) {
                throw new UncheckedIOException("Imported, but cannot delete " + zip.getFileName(), e);
            }
        }
        return new ImportResult(report, deleteAfter);
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0;
        }
    }

    @Serdeable
    public record ImportFile(String name, long bytes) {
    }

    @Serdeable
    public record ImportResult(ImportReport report, boolean deleted) {
    }
}
