package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.ActivityAssembler;
import ddns.wadosm.footprint.activity.ActivityAssembler.Assembled;
import ddns.wadosm.footprint.activity.ActivitySource;
import ddns.wadosm.footprint.activity.ExportedActivity;
import ddns.wadosm.footprint.activity.GpxTrack;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.background.BackgroundJob;
import ddns.wadosm.footprint.calories.CalorieService;
import ddns.wadosm.footprint.store.ActivityBundle;
import ddns.wadosm.footprint.store.ActivityStore;
import ddns.wadosm.footprint.strava.parse.ActivityListParser;
import ddns.wadosm.footprint.strava.parse.ActivityStreams;
import ddns.wadosm.footprint.strava.parse.StreamsParser;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Rebuilds activities and routes from their stored raw payloads, e.g. after a parser fix - without a single request
 * to Strava. An activity whose payloads no longer parse is left as it is and listed in the result.
 */
@Slf4j
@Singleton
public class ReparseService {

    private static final int BATCH_SIZE = 25;
    private static final int MAX_LISTED_FAILURES = 20;

    private final ActivityStore activityStore;
    private final ActivityListParser listParser;
    private final StreamsParser streamsParser;
    private final ExportCsvParser csvParser;
    private final GpxParser gpxParser;
    private final CalorieService calorieService;
    private final FootprintProperties properties;
    private final BackgroundJob<ReparseResult> job;

    public ReparseService(ActivityStore activityStore, ActivityListParser listParser, StreamsParser streamsParser, ExportCsvParser csvParser,
                          GpxParser gpxParser, CalorieService calorieService, FootprintProperties properties, Clock clock) {
        this.activityStore = activityStore;
        this.listParser = listParser;
        this.streamsParser = streamsParser;
        this.csvParser = csvParser;
        this.gpxParser = gpxParser;
        this.calorieService = calorieService;
        this.properties = properties;
        this.job = new BackgroundJob<>("reparse", clock);
    }

    public boolean start() {
        return job.start("wszystkie aktywności", this::reparseAll);
    }

    public BackgroundJob.Status<ReparseResult> status() {
        return job.status();
    }

    ReparseResult reparseAll(BackgroundJob.Progress progress) {
        List<Activity> activities = activityStore.all();
        progress.total(activities.size());
        List<ActivityBundle> batch = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        int reparsed = 0;
        int done = 0;
        for (Activity activity : activities) {
            try {
                Optional<Assembled> assembled = reparse(activity);
                if (assembled.isPresent()) {
                    batch.add(new ActivityBundle(calorieService.withCalories(assembled.get().activity()), assembled.get().route(), List.of()));
                    reparsed++;
                }
            } catch (RuntimeException e) {
                failures.add(activity.id() + ": " + e.getMessage());
            }
            if (batch.size() == BATCH_SIZE) {
                activityStore.save(batch);
                batch.clear();
            }
            progress.done(++done);
        }
        activityStore.save(batch);
        log.info("Reparsed {} of {} activities, {} failed", reparsed, activities.size(), failures.size());
        return new ReparseResult(activities.size(), reparsed, failures.size(), failures.stream().limit(MAX_LISTED_FAILURES).toList());
    }

    Optional<Assembled> reparse(Activity activity) {
        Map<PayloadKind, String> payloads = activityStore.payloads(activity.id()).stream()
                .collect(Collectors.toMap(RawPayload::kind, RawPayload::content));
        if (activity.source() == ActivitySource.STRAVA && payloads.containsKey(PayloadKind.STRAVA_LIST_ITEM)) {
            Optional<ActivityStreams> streams = Optional.ofNullable(payloads.get(PayloadKind.STRAVA_STREAMS_OTHER))
                    .map(other -> streamsParser.parse(activity.id(), Optional.ofNullable(payloads.get(PayloadKind.STRAVA_STREAMS_LATLNG)), other));
            return Optional.of(ActivityAssembler.fromStrava(listParser.parseItem(payloads.get(PayloadKind.STRAVA_LIST_ITEM)), streams));
        }
        if (payloads.containsKey(PayloadKind.EXPORT_CSV_ROW)) {
            ExportedActivity exported = csvParser.parse(payloads.get(PayloadKind.EXPORT_CSV_ROW)).getFirst();
            Optional<GpxTrack> track = Optional.ofNullable(payloads.get(PayloadKind.EXPORT_GPX)).map(gpx -> gpxParser.parse(exported.fileName(), gpx));
            return Optional.of(ActivityAssembler.fromExport(exported, track, properties.zone()));
        }
        return Optional.empty();
    }

    /**
     * @param failures the first of them, "id: reason"
     */
    @Serdeable
    public record ReparseResult(int activities, int reparsed, int failed, List<String> failures) {
    }
}
