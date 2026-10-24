package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivityAssembler;
import ddns.wadosm.footprint.activity.ActivityAssembler.Assembled;
import ddns.wadosm.footprint.activity.ActivitySource;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.ActivityStore;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import ddns.wadosm.footprint.strava.http.FailedResponseSink;
import ddns.wadosm.footprint.strava.http.StravaRun;
import ddns.wadosm.footprint.strava.parse.ActivityListPage;
import ddns.wadosm.footprint.strava.parse.ActivityListParser;
import ddns.wadosm.footprint.strava.parse.ActivityPage;
import ddns.wadosm.footprint.strava.parse.ActivityPageParser;
import ddns.wadosm.footprint.strava.parse.ActivityStreams;
import ddns.wadosm.footprint.strava.parse.ListedActivity;
import ddns.wadosm.footprint.strava.parse.LoggedInPage;
import ddns.wadosm.footprint.strava.parse.LoggedInPageParser;
import ddns.wadosm.footprint.strava.parse.StreamsParser;
import ddns.wadosm.footprint.strava.session.Redactor;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * One sync, requesting what a person looking for new activities would (docs/research.md §10.1): the My Activities
 * page, its first list page (more only while every listed activity is new), then for each new activity its page and
 * the two streams calls that page makes. A known activity is refetched the same way only when its track changed on
 * Strava (cropped), seen in the listed values or in a stored route that no longer spans the elapsed time; other changes are taken from the list alone. Nothing is written until every response of the
 * run has been fetched and validated.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
public class SyncService {

    private static final String JSON = "application/json";
    private static final String HTML = "text/html";
    private static final int OK = 200;
    private static final int ROUTE_SPAN_TOLERANCE_SECONDS = 60;

    private final LoggedInPageParser loggedInPageParser;
    private final ActivityListParser listParser;
    private final ActivityPageParser pageParser;
    private final StreamsParser streamsParser;
    private final ActivityStore activityStore;
    private final CalorieService calorieService;
    private final FailedResponseSink failedResponses;
    private final Redactor redactor;
    private final FootprintProperties properties;
    private final Clock clock;

    public SyncResult sync(StravaRun run) {
        String trainingHtml = run.page(StravaPaths.TRAINING, StravaPaths.DASHBOARD);
        LoggedInPage training = parsed("training page", HTML, trainingHtml, () -> loggedInPageParser.parse("training page", trainingHtml));

        Listing listing = list(run, training);
        Map<Long, Activity> stored = activityStore.find(listing.activities().keySet());
        List<ListedActivity> fresh = listing.activities().values().stream()
                .filter(listed -> !stored.containsKey(listed.id()))
                .toList();
        Map<Long, Integer> routeSpans = activityStore.routeSpans(stored.keySet());
        List<ListedActivity> retracked = listing.activities().values().stream()
                .filter(listed -> stored.containsKey(listed.id()) && (ActivityAssembler.trackDiffers(stored.get(listed.id()), listed)
                        || routeOutdated(stored.get(listed.id()), Optional.ofNullable(routeSpans.get(listed.id())), listed)))
                .toList();
        List<ListedActivity> toFetch = Stream.concat(fresh.stream(), retracked.stream())
                .sorted(Comparator.comparing(ListedActivity::startTime))
                .limit(properties.throttle().maxNewActivitiesPerRun())
                .toList();
        // A retracked activity left for a later run is not updated from the list, so it is still seen as retracked then
        List<Activity> changed = listing.activities().values().stream()
                .filter(listed -> stored.containsKey(listed.id()) && !retracked.contains(listed)
                        && ActivityAssembler.listedValuesDiffer(stored.get(listed.id()), listed))
                .map(listed -> ActivityAssembler.withListedValues(stored.get(listed.id()), listed))
                .toList();

        Instant capturedAt = clock.instant();
        List<ActivityBundle> bundles = new ArrayList<>();
        for (ListedActivity listed : toFetch) {
            bundles.add(fetch(run, listed, listing.rawModels().get(listed.id()), capturedAt));
        }

        activityStore.save(bundles);
        activityStore.update(calorieService.withCalories(changed));
        run.finishAccepted();
        long refetched = toFetch.stream().filter(retracked::contains).count();
        SyncResult result = new SyncResult(bundles.size() - (int) refetched, changed.size() + (int) refetched,
                fresh.size() + retracked.size() - toFetch.size(), run.requests());
        log.info("Sync finished: {}", result);
        return result;
    }

    private Listing list(StravaRun run, LoggedInPage training) {
        UUID searchSession = UUID.randomUUID();
        Map<Long, ListedActivity> activities = new LinkedHashMap<>();
        Map<Long, String> rawModels = new LinkedHashMap<>();
        int perPage = 0;
        for (int page = 1; page <= properties.throttle().maxListPages(); page++) {
            String json = run.json(StravaPaths.list(searchSession, page, perPage), StravaPaths.TRAINING_URL, training.csrfToken());
            ActivityListPage parsed = parsed("training_activities page " + page, JSON, json, () -> listParser.parse(json));
            parsed.activities().forEach(activity -> activities.put(activity.id(), activity));
            rawModels.putAll(parsed.rawModels());
            perPage = parsed.perPage();
            boolean allNew = activityStore.find(parsed.rawModels().keySet()).isEmpty();
            boolean lastPage = parsed.activities().isEmpty() || (long) page * parsed.perPage() >= parsed.total();
            if (!allNew || lastPage) {
                break;
            }
        }
        return new Listing(activities, rawModels);
    }

    private ActivityBundle fetch(StravaRun run, ListedActivity listed, String rawModel, Instant capturedAt) {
        long id = listed.id();
        String html = run.page(StravaPaths.activity(id), StravaPaths.TRAINING_URL);
        ActivityPage page = parsed("activity page", HTML, html, () -> pageParser.parse(id, html));
        List<RawPayload> payloads = new ArrayList<>(List.of(
                new RawPayload(id, PayloadKind.STRAVA_LIST_ITEM, capturedAt, rawModel),
                new RawPayload(id, PayloadKind.STRAVA_PAGE, capturedAt, redactor.redact(html))));
        Optional<ActivityStreams> streams = Optional.empty();
        if (page.hasStreams()) {
            String referer = StravaPaths.activityUrl(id);
            String token = page.loggedIn().csrfToken();
            Optional<String> latlng = listed.hasLatlng()
                    ? Optional.of(run.json(StravaPaths.streams(id, StravaPaths.LATLNG_STREAMS, clock.millis()), referer, token))
                    : Optional.empty();
            String other = run.json(StravaPaths.streams(id, StravaPaths.OTHER_STREAMS, clock.millis()), referer, token);
            streams = Optional.of(parsed("streams", JSON, other, () -> streamsParser.parse(id, latlng, other)));
            latlng.ifPresent(json -> payloads.add(new RawPayload(id, PayloadKind.STRAVA_STREAMS_LATLNG, capturedAt, json)));
            payloads.add(new RawPayload(id, PayloadKind.STRAVA_STREAMS_OTHER, capturedAt, other));
        }
        Assembled assembled = ActivityAssembler.fromStrava(listed, streams);
        return new ActivityBundle(calorieService.withCalories(assembled.activity()), assembled.route(), payloads);
    }

    // A route from the streams spans the elapsed time; one that does not was fetched before the track was cropped and the
    // list values were taken over since. Exported routes often span less (pauses at the ends), so they are not checked.
    private static boolean routeOutdated(Activity stored, Optional<Integer> routeSpan, ListedActivity listed) {
        return stored.source() == ActivitySource.STRAVA
                && routeSpan.filter(span -> Math.abs(span - listed.elapsedSeconds()) > ROUTE_SPAN_TOLERANCE_SECONDS).isPresent();
    }

    // A response that does not parse is kept (redacted) before the run is aborted
    private <T> T parsed(String name, String contentType, String body, Supplier<T> parser) {
        try {
            return parser.get();
        } catch (SchemaMismatchException e) {
            failedResponses.keep(name, e.getMessage(), OK, contentType, redactor.redact(body));
            throw e;
        }
    }

    private record Listing(Map<Long, ListedActivity> activities, Map<Long, String> rawModels) {
    }
}
