package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivityAssembler;
import ddns.wadosm.footprint.activity.ActivityAssembler.Assembled;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.background.BackgroundJob;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.InMemoryActivityStore;
import ddns.wadosm.footprint.strava.parse.ActivityListPage;
import ddns.wadosm.footprint.strava.parse.ActivityListParser;
import ddns.wadosm.footprint.strava.parse.StreamsParser;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static ddns.wadosm.footprint.RawResponses.RUN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class ReparseServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-17T08:00:00Z");
    private static final long WALK_EXPORT_ID = 20596922729L;

    @Mock
    CalorieService calorieService;

    private final ObjectMapper objectMapper = ObjectMapper.getDefault();
    private final ActivityListParser listParser = new ActivityListParser(objectMapper);
    private final StreamsParser streamsParser = new StreamsParser(objectMapper);
    private final InMemoryActivityStore store = new InMemoryActivityStore();
    private ReparseService service;

    @BeforeEach
    void setUp() {
        lenient().when(calorieService.withCalories(any(Activity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        FootprintProperties properties = new FootprintProperties(1, "s", "i", "http://app/", ZoneId.of("Europe/Warsaw"), null);
        service = new ReparseService(store, listParser, streamsParser, new ExportCsvParser(), new GpxParser(), calorieService, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void stored_payloads_rebuild_the_same_activities_and_routes_for_both_sources() {
        ActivityListPage page = listParser.parse(RawResponses.read("strava/training-activities-page-1.json"));
        String latlng = RawResponses.latlngStreams("run", RUN_ID);
        String other = RawResponses.otherStreams("run", RUN_ID);
        Assembled run = ActivityAssembler.fromStrava(page.activities().getFirst(),
                Optional.of(streamsParser.parse(RUN_ID, Optional.of(latlng), other)));
        ExportCsvParser.ParsedRow walkRow = new ExportCsvParser().parseRows(RawResponses.read("export/activities.csv")).get(1);
        String walkGpx = RawResponses.read("export/activities/20596922729.gpx");
        Assembled walk = ActivityAssembler.fromExport(walkRow.activity(), Optional.of(new GpxParser().parse("walk", walkGpx)),
                ZoneId.of("Europe/Warsaw"));
        Activity broken = renamed(walk.activity(), "nazwa sprzed poprawki");
        store.save(List.of(
                new ActivityBundle(renamed(run.activity(), "nazwa sprzed poprawki"), Optional.empty(), List.of(
                        new RawPayload(RUN_ID, PayloadKind.STRAVA_LIST_ITEM, NOW, page.rawModels().get(RUN_ID)),
                        new RawPayload(RUN_ID, PayloadKind.STRAVA_STREAMS_LATLNG, NOW, latlng),
                        new RawPayload(RUN_ID, PayloadKind.STRAVA_STREAMS_OTHER, NOW, other))),
                new ActivityBundle(broken, Optional.empty(), List.of(
                        new RawPayload(WALK_EXPORT_ID, PayloadKind.EXPORT_CSV_ROW, NOW, walkRow.csv()),
                        new RawPayload(WALK_EXPORT_ID, PayloadKind.EXPORT_GPX, NOW, walkGpx)))));

        ReparseService.ReparseResult result = service.reparseAll(new BackgroundJob.Progress(new AtomicInteger(), new AtomicInteger()));

        assertThat(result).isEqualTo(new ReparseService.ReparseResult(2, 2, 0, List.of()));
        assertThat(store.find(RUN_ID)).contains(run.activity());
        assertThat(store.route(RUN_ID)).isEqualTo(run.route());
        assertThat(store.find(WALK_EXPORT_ID)).contains(walk.activity());
        assertThat(store.payloads(RUN_ID)).hasSize(3);
    }

    @Test
    void activity_whose_payloads_fail_is_listed_and_left_unchanged() {
        Activity activity = ActivityAssembler.fromStrava(listParser.parse(RawResponses.read("strava/training-activities-page-1.json"))
                .activities().getFirst(), Optional.empty()).activity();
        store.save(List.of(new ActivityBundle(activity, Optional.empty(),
                List.of(new RawPayload(RUN_ID, PayloadKind.STRAVA_LIST_ITEM, NOW, "{\"id\":\"x\"}")))));

        ReparseService.ReparseResult result = service.reparseAll(new BackgroundJob.Progress(new AtomicInteger(), new AtomicInteger()));

        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.failures().getFirst()).startsWith(RUN_ID + ": training_activities item changed");
        assertThat(store.find(RUN_ID)).contains(activity);
    }

    private static Activity renamed(Activity activity, String name) {
        return new Activity(activity.id(), name, activity.description(), activity.sportType(), activity.startTime(), activity.utcOffsetSeconds(),
                activity.distanceMeters(), activity.movingSeconds(), activity.elapsedSeconds(), activity.elevationGainMeters(), activity.trainer(),
                activity.commute(), activity.averageHeartRate(), activity.maxHeartRate(), activity.hasRoute(), activity.gpsCorrection(), activity.source(),
                activity.calories());
    }
}
