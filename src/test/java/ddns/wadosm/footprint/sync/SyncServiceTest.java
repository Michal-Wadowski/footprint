package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.RawResponses;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivityAssembler;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.activity.Route;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.InMemoryActivityStore;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import ddns.wadosm.footprint.strava.http.FailedResponseSink;
import ddns.wadosm.footprint.strava.http.StravaRun;
import ddns.wadosm.footprint.strava.parse.ActivityListParser;
import ddns.wadosm.footprint.strava.parse.ActivityPageParser;
import ddns.wadosm.footprint.strava.parse.ListedActivity;
import ddns.wadosm.footprint.strava.parse.LoggedInPageParser;
import ddns.wadosm.footprint.strava.parse.StreamsParser;
import ddns.wadosm.footprint.strava.session.Redactor;
import ddns.wadosm.footprint.strava.session.SessionStore;
import io.micronaut.serde.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static ddns.wadosm.footprint.RawResponses.RUN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyncServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-17T08:00:00Z");
    private static final String TOKEN = "TEST-CSRF-TOKEN";
    private static final String TRAINING_PAGE = RawResponses.read("strava/training-page.html");
    private static final String LIST_PAGE_1 = RawResponses.read("strava/training-activities-page-1.json");
    private static final String RUN_LATLNG = "/activities/" + RUN_ID + "/streams?stream_types%5B%5D=resting&stream_types%5B%5D=latlng";
    private static final String RUN_OTHER = "/activities/" + RUN_ID + "/streams?stream_types%5B%5D=resting&stream_types%5B%5D=altitude";
    private static final int PAGE_SIZE = 20;
    private static final double CROP_METERS = 350;
    private static final int CROP_SECONDS = 120;
    private static final int UNCROPPED_TIME_FACTOR = 2;

    @Mock
    StravaRun run;
    @Mock
    CalorieService calorieService;
    @Mock
    FailedResponseSink failedResponses;
    @Mock
    SessionStore sessionStore;

    private final ObjectMapper objectMapper = ObjectMapper.getDefault();
    private final ActivityListParser listParser = new ActivityListParser(objectMapper);
    private final InMemoryActivityStore store = new InMemoryActivityStore();
    private final List<ListedActivity> listed = listParser.parse(LIST_PAGE_1).activities();

    @BeforeEach
    void setUp() {
        lenient().when(calorieService.withCalories(any(Activity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(calorieService.withCalories(any(List.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(run.page(eq("/athlete/training"), anyString())).thenReturn(TRAINING_PAGE);
        lenient().when(run.json(startsWith("/athlete/training_activities"), anyString(), eq(TOKEN))).thenReturn(LIST_PAGE_1);
    }

    @Test
    void new_activity_is_fetched_like_viewing_it_and_stored_with_route_and_sources() {
        storeAllListedExcept(RUN_ID);
        when(run.page(eq("/activities/" + RUN_ID), anyString())).thenReturn(RawResponses.activityPage("run", RUN_ID));
        when(run.json(startsWith(RUN_LATLNG), anyString(), eq(TOKEN))).thenReturn(RawResponses.latlngStreams("run", RUN_ID));
        when(run.json(startsWith(RUN_OTHER), anyString(), eq(TOKEN))).thenReturn(RawResponses.otherStreams("run", RUN_ID));
        when(run.requests()).thenReturn(5);

        SyncResult result = service(5, 3).sync(run);

        assertThat(result).isEqualTo(new SyncResult(1, 0, 0, 5));
        InOrder order = inOrder(run);
        order.verify(run).page("/athlete/training", "https://www.strava.com/dashboard");
        order.verify(run).json(startsWith("/athlete/training_activities?keywords=&sport_type="), eq("https://www.strava.com/athlete/training"),
                eq(TOKEN));
        order.verify(run).page("/activities/" + RUN_ID, "https://www.strava.com/athlete/training");
        order.verify(run).json(startsWith(RUN_LATLNG), eq("https://www.strava.com/activities/" + RUN_ID), eq(TOKEN));
        order.verify(run).json(startsWith(RUN_OTHER), eq("https://www.strava.com/activities/" + RUN_ID), eq(TOKEN));
        order.verify(run).finishAccepted();
        Activity run = store.find(RUN_ID).orElseThrow();
        assertThat(run.name()).isEqualTo("Popołudniowy bieg");
        assertThat(run.hasRoute()).isTrue();
        assertThat(store.route(RUN_ID).orElseThrow().hidden()).contains(true, false);
        assertThat(store.payloads(RUN_ID)).extracting(RawPayload::kind).containsExactlyInAnyOrder(PayloadKind.STRAVA_LIST_ITEM,
                PayloadKind.STRAVA_PAGE, PayloadKind.STRAVA_STREAMS_LATLNG, PayloadKind.STRAVA_STREAMS_OTHER);
    }

    @Test
    void stored_list_item_parses_back_to_the_listed_activity() {
        storeAllListedExcept(RUN_ID);
        stubRunActivity();

        service(5, 3).sync(run);

        String listItem = payload(RUN_ID, PayloadKind.STRAVA_LIST_ITEM);
        assertThat(listParser.parseItem(listItem)).isEqualTo(listed.getFirst());
        assertThat(payload(RUN_ID, PayloadKind.STRAVA_PAGE)).doesNotContain(TOKEN).contains(Redactor.REDACTED);
    }

    @Test
    void renamed_activity_is_updated_from_the_list_without_fetching_it() {
        storeAllListedExcept();
        Activity stored = store.find(RUN_ID).orElseThrow();
        store.update(List.of(ActivityAssembler.withListedValues(stored, renamed(listed.getFirst(), "Stara nazwa"))));

        SyncResult result = service(5, 3).sync(run);

        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.added()).isZero();
        assertThat(store.find(RUN_ID).orElseThrow().name()).isEqualTo("Popołudniowy bieg");
        verify(run, never()).page(startsWith("/activities/"), anyString());
    }

    @Test
    void cropped_activity_is_refetched_with_its_route() {
        storeAllListedExcept();
        Activity stored = store.find(RUN_ID).orElseThrow();
        store.update(List.of(ActivityAssembler.withListedValues(stored, cropped(listed.getFirst()))));
        stubRunActivity();

        SyncResult result = service(5, 3).sync(run);

        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.added()).isZero();
        assertThat(store.find(RUN_ID).orElseThrow().elapsedSeconds()).isEqualTo(listed.getFirst().elapsedSeconds());
        assertThat(store.route(RUN_ID)).isPresent();
        verify(run).page(eq("/activities/" + RUN_ID), anyString());
    }

    @Test
    void activity_whose_route_outlasts_the_cropped_elapsed_time_is_refetched() {
        storeAllListedExcept(RUN_ID);
        stubRunActivity();
        service(5, 3).sync(run);
        Route route = store.route(RUN_ID).orElseThrow();
        Route uncropped = new Route(RUN_ID, route.latitude(), route.longitude(), route.hidden(),
                route.time().stream().map(second -> second * UNCROPPED_TIME_FACTOR).toList(), route.distance(), route.altitude(),
                route.heartRate(), route.cadence());
        store.save(List.of(new ActivityBundle(store.find(RUN_ID).orElseThrow(), Optional.of(uncropped), List.of())));

        SyncResult result = service(5, 3).sync(run);

        assertThat(result.updated()).isEqualTo(1);
        assertThat(store.route(RUN_ID)).contains(route);
        verify(run, times(2)).page(eq("/activities/" + RUN_ID), anyString());
    }

    @Test
    void route_spanning_the_elapsed_time_is_not_refetched() {
        storeAllListedExcept(RUN_ID);
        stubRunActivity();
        service(5, 3).sync(run);

        SyncResult result = service(5, 3).sync(run);

        assertThat(result.updated()).isZero();
        verify(run, times(1)).page(eq("/activities/" + RUN_ID), anyString());
    }

    @Test
    void cropped_activity_over_the_limit_is_left_unchanged_for_the_next_run() {
        storeAllListedExcept();
        Activity stored = store.find(RUN_ID).orElseThrow();
        Activity before = ActivityAssembler.withListedValues(stored, cropped(listed.getFirst()));
        store.update(List.of(before));

        SyncResult result = service(0, 3).sync(run);

        assertThat(result.pending()).isEqualTo(1);
        assertThat(store.find(RUN_ID)).contains(before);
        verify(run, never()).page(startsWith("/activities/"), anyString());
    }

    @Test
    void next_list_page_is_fetched_only_while_every_listed_activity_is_new() {
        when(run.json(startsWith("/athlete/training_activities"), anyString(), eq(TOKEN)))
                .thenReturn(LIST_PAGE_1, LIST_PAGE_1.replace("\"page\":1", "\"page\":2"));

        SyncResult result = service(0, 2).sync(run);

        verify(run).json(endsWith("&new_activity_only=false"), anyString(), eq(TOKEN));
        verify(run).json(endsWith("&new_activity_only=false&page=2&per_page=20"), anyString(), eq(TOKEN));
        assertThat(result.pending()).as("per-run limit of 0 leaves every new activity for later").isEqualTo(PAGE_SIZE);
    }

    @Test
    void per_run_limit_takes_the_oldest_new_activities_first() {
        storeAllListedExcept(RUN_ID, listed.get(1).id());
        long older = listed.get(1).id();
        when(run.page(eq("/activities/" + older), anyString())).thenReturn(RawResponses.activityPage("run", RUN_ID));

        assertThatThrownBy(() -> service(1, 3).sync(run)).isInstanceOf(SchemaMismatchException.class);

        verify(run).page(eq("/activities/" + older), anyString());
        verify(run, never()).page(eq("/activities/" + RUN_ID), anyString());
    }

    @Test
    void a_response_that_does_not_parse_aborts_the_run_without_writing_and_is_kept() {
        storeAllListedExcept(RUN_ID, listed.get(1).id());
        long older = listed.get(1).id();
        when(run.page(eq("/activities/" + older), anyString())).thenReturn(RawResponses.activityPage("ride", RawResponses.RIDE_ID));
        int savesBefore = store.saves();

        assertThatThrownBy(() -> service(5, 3).sync(run)).isInstanceOf(SchemaMismatchException.class)
                .hasMessageContaining("PageView is for activity");

        assertThat(store.saves()).isEqualTo(savesBefore);
        assertThat(store.find(RUN_ID)).isEmpty();
        verify(failedResponses).keep(eq("activity page"), anyString(), eq(200), eq("text/html"), anyString());
        verify(run, never()).finishAccepted();
    }

    @Test
    void changed_list_structure_is_kept_and_aborts() {
        when(run.json(startsWith("/athlete/training_activities"), anyString(), eq(TOKEN))).thenReturn("{\"models\":[]}");

        assertThatThrownBy(() -> service(5, 3).sync(run)).isInstanceOf(SchemaMismatchException.class);

        verify(failedResponses).keep(eq("training_activities page 1"), anyString(), eq(200), eq("application/json"), eq("{\"models\":[]}"));
    }

    private void stubRunActivity() {
        when(run.page(eq("/activities/" + RUN_ID), anyString())).thenReturn(RawResponses.activityPage("run", RUN_ID));
        when(run.json(startsWith(RUN_LATLNG), anyString(), eq(TOKEN))).thenReturn(RawResponses.latlngStreams("run", RUN_ID));
        when(run.json(startsWith(RUN_OTHER), anyString(), eq(TOKEN))).thenReturn(RawResponses.otherStreams("run", RUN_ID));
    }

    private String payload(long id, PayloadKind kind) {
        return store.payloads(id).stream().filter(payload -> payload.kind() == kind).findFirst().orElseThrow().content();
    }

    private void storeAllListedExcept(Long... ids) {
        List<Long> excluded = List.of(ids);
        store.save(listed.stream()
                .filter(activity -> !excluded.contains(activity.id()))
                .map(activity -> new ActivityBundle(ActivityAssembler.fromStrava(activity, Optional.empty()).activity(), Optional.empty(), List.of()))
                .toList());
    }

    private static ListedActivity renamed(ListedActivity activity, String name) {
        return new ListedActivity(activity.id(), name, activity.description(), activity.sportType(), activity.startTime(),
                activity.utcOffsetSeconds(), activity.distanceMeters(), activity.movingSeconds(), activity.elapsedSeconds(),
                activity.elevationGainMeters(), activity.hasLatlng(), activity.trainer(), activity.commute(), activity.privateActivity(),
                activity.visibility());
    }

    private static ListedActivity cropped(ListedActivity activity) {
        return new ListedActivity(activity.id(), activity.name(), activity.description(), activity.sportType(), activity.startTime(),
                activity.utcOffsetSeconds(), activity.distanceMeters() + CROP_METERS, activity.movingSeconds() + CROP_SECONDS,
                activity.elapsedSeconds() + CROP_SECONDS, activity.elevationGainMeters(), activity.hasLatlng(), activity.trainer(),
                activity.commute(), activity.privateActivity(), activity.visibility());
    }

    private SyncService service(int maxNewPerRun, int maxListPages) {
        FootprintProperties properties = new FootprintProperties(RawResponses.ATHLETE_ID, "s", "i", "http://app/", ZoneOffset.UTC,
                new FootprintProperties.Throttle(Duration.ZERO, Duration.ZERO, 20, maxListPages, maxNewPerRun, 3, Duration.ZERO, Duration.ZERO));
        LoggedInPageParser loggedIn = new LoggedInPageParser(objectMapper, properties);
        return new SyncService(loggedIn, listParser, new ActivityPageParser(loggedIn, objectMapper), new StreamsParser(objectMapper), store,
                calorieService, failedResponses, new Redactor(sessionStore), properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
