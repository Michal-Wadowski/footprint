package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivityAssembler;
import ddns.wadosm.footprint.activity.ActivityAssembler.Assembled;
import ddns.wadosm.footprint.activity.ActivitySource;
import ddns.wadosm.footprint.activity.GpxTrack;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.export.ExportCsvParser.ParsedRow;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.ActivityStore;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Imports the official export ZIP. Everything is validated first - CSV header and rows, presence and format of every
 * track file, every GPX parsed - and only then written, so a bad export leaves the store untouched. Activities
 * already mirrored from strava.com are skipped (they carry privacy flags the export lacks); export activities are
 * overwritten, so importing twice changes nothing.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
public class ExportImporter {

    private static final String GPX = ".gpx";
    private static final String GPX_GZ = ".gpx.gz";
    private static final int BATCH_SIZE = 25;
    private static final int MAX_LISTED_MISMATCHES = 20;

    private final ExportCsvParser csvParser;
    private final GpxParser gpxParser;
    private final ActivityStore activityStore;
    private final CalorieService calorieService;
    private final FootprintProperties properties;
    private final Clock clock;

    public ImportReport importZip(Path zipPath, IntConsumer progress) {
        return importZip(zipPath, progress, rows -> {
        });
    }

    /**
     * @param progress called with the number of rows done, counting both passes (2 × rows in total)
     * @param rowCount called once the CSV is read
     */
    public ImportReport importZip(Path zipPath, IntConsumer progress, IntConsumer rowCount) {
        try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
            List<ParsedRow> rows = rows(zip);
            rowCount.accept(rows.size());
            validateTracks(zip, rows, progress);
            Map<Long, Activity> existing = activityStore.find(rows.stream().map(row -> row.activity().id()).toList());
            List<ParsedRow> toImport = rows.stream()
                    .filter(row -> Optional.ofNullable(existing.get(row.activity().id())).map(Activity::source).orElse(ActivitySource.EXPORT)
                            == ActivitySource.EXPORT)
                    .toList();
            Instant capturedAt = clock.instant();
            List<ActivityBundle> batch = new ArrayList<>();
            int done = rows.size();
            for (ParsedRow row : toImport) {
                batch.add(bundle(zip, row, capturedAt));
                if (batch.size() == BATCH_SIZE) {
                    activityStore.save(batch);
                    batch.clear();
                }
                progress.accept(++done);
            }
            activityStore.save(batch);
            progress.accept(2 * rows.size());
            ImportReport report = new ImportReport(rows.size(), toImport.size(), rows.size() - toImport.size());
            log.info("Imported {}: {}", zipPath.getFileName(), report);
            return report;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + zipPath.getFileName(), e);
        }
    }

    private List<ParsedRow> rows(ZipFile zip) throws IOException {
        ZipEntry csv = Optional.ofNullable(zip.getEntry(ExportCsvParser.FILE))
                .orElseThrow(() -> new SchemaMismatchException("export", "no " + ExportCsvParser.FILE + " in the ZIP"));
        return csvParser.parseRows(text(zip, csv));
    }

    private void validateTracks(ZipFile zip, List<ParsedRow> rows, IntConsumer progress) {
        List<String> mismatches = new ArrayList<>();
        int done = 0;
        for (ParsedRow row : rows) {
            try {
                track(zip, row.activity().fileName());
            } catch (SchemaMismatchException e) {
                mismatches.addAll(e.getMismatches().stream().map(mismatch -> row.activity().fileName() + ": " + mismatch).toList());
            }
            progress.accept(++done);
        }
        if (!mismatches.isEmpty()) {
            List<String> listed = new ArrayList<>(mismatches.subList(0, Math.min(MAX_LISTED_MISMATCHES, mismatches.size())));
            if (mismatches.size() > MAX_LISTED_MISMATCHES) {
                listed.add("... and " + (mismatches.size() - MAX_LISTED_MISMATCHES) + " more");
            }
            throw new SchemaMismatchException("export track files", listed);
        }
    }

    private ActivityBundle bundle(ZipFile zip, ParsedRow row, Instant capturedAt) {
        String fileName = row.activity().fileName();
        String gpx = gpxText(zip, fileName);
        GpxTrack track = gpxParser.parse(fileName, gpx);
        Assembled assembled = ActivityAssembler.fromExport(row.activity(), Optional.of(track), properties.zone());
        long id = row.activity().id();
        return new ActivityBundle(calorieService.withCalories(assembled.activity()), assembled.route(), List.of(
                new RawPayload(id, PayloadKind.EXPORT_CSV_ROW, capturedAt, row.csv()),
                new RawPayload(id, PayloadKind.EXPORT_GPX, capturedAt, gpx)));
    }

    private GpxTrack track(ZipFile zip, String fileName) {
        return gpxParser.parse(fileName, gpxText(zip, fileName));
    }

    // Plain or gzipped GPX only: the analysed export holds no FIT or TCX files (docs/research.md §8)
    private static String gpxText(ZipFile zip, String fileName) {
        if (!fileName.endsWith(GPX) && !fileName.endsWith(GPX_GZ)) {
            throw new SchemaMismatchException(fileName, "unsupported track format (only .gpx and .gpx.gz are imported)");
        }
        ZipEntry entry = Optional.ofNullable(zip.getEntry(fileName))
                .orElseThrow(() -> new SchemaMismatchException(fileName, "missing in the ZIP"));
        try (InputStream input = zip.getInputStream(entry);
             InputStream content = fileName.endsWith(GPX_GZ) ? new GZIPInputStream(input) : input) {
            return new String(content.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SchemaMismatchException(fileName, "unreadable (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static String text(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream input = zip.getInputStream(entry)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * @param skipped already mirrored from strava.com
     */
    @Serdeable
    public record ImportReport(int rows, int imported, int skipped) {
    }
}
