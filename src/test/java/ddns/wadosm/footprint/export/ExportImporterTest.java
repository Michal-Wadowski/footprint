package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivitySource;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.export.ExportImporter.ImportReport;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.InMemoryActivityStore;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class ExportImporterTest {

    private static final Instant NOW = Instant.parse("2026-10-17T10:00:00Z");
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final String CSV = RawResponses.read("export/activities.csv");
    private static final String RUN_GPX = RawResponses.read("export/activities/20610717098.gpx");
    private static final String WALK_GPX = RawResponses.read("export/activities/20596922729.gpx");
    private static final int CEST_OFFSET_SECONDS = 7200;
    private static final int ROWS = 5;

    @TempDir
    Path directory;
    @Mock
    CalorieService calorieService;

    private final InMemoryActivityStore store = new InMemoryActivityStore();
    private ExportImporter importer;
    private final List<Integer> progress = new ArrayList<>();

    @BeforeEach
    void setUp() {
        lenient().when(calorieService.withCalories(any(Activity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        FootprintProperties properties = new FootprintProperties(1, "s", "i", "http://app/", WARSAW, null);
        importer = new ExportImporter(new ExportCsvParser(), new GpxParser(), store, calorieService, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void imports_every_row_with_route_payloads_and_local_offset() throws IOException {
        Path zip = zip(allTracks());

        ImportReport report = importer.importZip(zip, progress::add);

        assertThat(report).isEqualTo(new ImportReport(ROWS, ROWS, 0));
        Activity run = store.find(20610717098L).orElseThrow();
        assertThat(run.source()).isEqualTo(ActivitySource.EXPORT);
        assertThat(run.utcOffsetSeconds()).isEqualTo(CEST_OFFSET_SECONDS);
        assertThat(run.hasRoute()).isTrue();
        assertThat(store.route(20610717098L).orElseThrow().hidden()).containsOnly(false);
        assertThat(store.payloads(20610717098L)).extracting(payload -> payload.kind())
                .containsExactlyInAnyOrder(PayloadKind.EXPORT_CSV_ROW, PayloadKind.EXPORT_GPX);
        assertThat(progress).last().isEqualTo(2 * ROWS);
    }

    @Test
    void gzipped_tracks_are_read() throws IOException {
        Map<String, byte[]> tracks = allTracks();
        tracks.put("activities/20610717098.gpx.gz", gzip(RUN_GPX));
        tracks.remove("activities/20610717098.gpx");
        Path zip = zip(tracks, CSV.replace("activities/20610717098.gpx", "activities/20610717098.gpx.gz"));

        importer.importZip(zip, progress::add);

        assertThat(store.route(20610717098L)).isPresent();
    }

    @Test
    void a_single_bad_track_aborts_before_anything_is_written() throws IOException {
        Map<String, byte[]> tracks = allTracks();
        tracks.put("activities/5679278302.gpx", "<gpx><trkpt lat=\"x\"".getBytes(StandardCharsets.UTF_8));
        tracks.remove("activities/19361119663.gpx");
        Path zip = zip(tracks);

        assertThatThrownBy(() -> importer.importZip(zip, progress::add))
                .isInstanceOfSatisfying(SchemaMismatchException.class, e -> assertThat(e.getMismatches()).satisfiesExactly(
                        missing -> assertThat(missing).isEqualTo("activities/19361119663.gpx: missing in the ZIP"),
                        broken -> assertThat(broken).startsWith("activities/5679278302.gpx: unreadable GPX")));
        assertThat(store.saves()).isZero();
    }

    @Test
    void activities_mirrored_from_strava_are_kept_and_reimport_is_idempotent() throws IOException {
        Activity mirrored = new Activity(20596922729L, "z Stravy", "", "Walk", NOW, 0, 1, 1, 1, Optional.empty(), false, false,
                Optional.empty(), Optional.empty(), true, Optional.empty(), ActivitySource.STRAVA, Optional.empty());
        store.save(List.of(new ActivityBundle(mirrored, Optional.empty(), List.of())));
        Path zip = zip(allTracks());

        ImportReport first = importer.importZip(zip, progress::add);
        ImportReport second = importer.importZip(zip, progress::add);

        assertThat(first).isEqualTo(new ImportReport(ROWS, ROWS - 1, 1));
        assertThat(second).isEqualTo(first);
        assertThat(store.find(20596922729L)).contains(mirrored);
        assertThat(store.all()).hasSize(ROWS);
    }

    private Map<String, byte[]> allTracks() {
        Map<String, byte[]> tracks = new LinkedHashMap<>();
        tracks.put("activities/20610717098.gpx", RUN_GPX.getBytes(StandardCharsets.UTF_8));
        tracks.put("activities/20596922729.gpx", WALK_GPX.getBytes(StandardCharsets.UTF_8));
        // The other rows reuse a fixture track: their content does not matter here
        List.of("20104909900", "19361119663", "5679278302")
                .forEach(id -> tracks.put("activities/" + id + ".gpx", WALK_GPX.getBytes(StandardCharsets.UTF_8)));
        return tracks;
    }

    private Path zip(Map<String, byte[]> tracks) throws IOException {
        return zip(tracks, CSV);
    }

    private Path zip(Map<String, byte[]> tracks, String csv) throws IOException {
        Path zip = directory.resolve("export_1.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            put(output, "activities.csv", csv.getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> track : tracks.entrySet()) {
                put(output, track.getKey(), track.getValue());
            }
        }
        return zip;
    }

    private static void put(ZipOutputStream output, String name, byte[] content) throws IOException {
        output.putNextEntry(new ZipEntry(name));
        output.write(content);
        output.closeEntry();
    }

    private static byte[] gzip(String text) throws IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        try (OutputStream output = new GZIPOutputStream(bytes)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }
}
