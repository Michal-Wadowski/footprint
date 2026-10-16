package ddns.wadosm.footprint.api;

import ddns.wadosm.footprint.activity.Route;
import ddns.wadosm.footprint.store.ActivityQuery;
import ddns.wadosm.footprint.store.ActivitySearchResult;
import ddns.wadosm.footprint.store.ActivitySort;
import ddns.wadosm.footprint.store.ActivityStore;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.QueryValue;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Browsing works on stored data only: nothing here reaches Strava.
 */
@Controller("/api/activities")
@ExecuteOn(TaskExecutors.BLOCKING)
@RequiredArgsConstructor
public class ActivitiesController {

    static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 500;

    private final ActivityStore activityStore;

    @Get
    public ActivityList list(@Nullable @QueryValue String q,
                             @Nullable @QueryValue List<String> type,
                             @Nullable @QueryValue LocalDate from,
                             @Nullable @QueryValue LocalDate to,
                             @Nullable @QueryValue ActivitySort sort,
                             @Nullable @QueryValue Integer offset,
                             @Nullable @QueryValue Integer limit) {
        ActivityQuery query = new ActivityQuery(Optional.ofNullable(q).orElse(""),
                Set.copyOf(Optional.ofNullable(type).orElseGet(List::of)),
                Optional.ofNullable(from), Optional.ofNullable(to),
                Optional.ofNullable(sort).orElse(ActivitySort.DATE_DESC),
                Math.max(0, Optional.ofNullable(offset).orElse(0)),
                Math.clamp(Optional.ofNullable(limit).orElse(DEFAULT_LIMIT), 1, MAX_LIMIT));
        ActivitySearchResult result = activityStore.search(query);
        return new ActivityList(result.activities().stream().map(ActivityDto::of).toList(), result.totals());
    }

    @Get("/types")
    public List<String> types() {
        return activityStore.sportTypes();
    }

    @Get("/{id}")
    public HttpResponse<ActivityDto> activity(long id) {
        return activityStore.find(id).map(ActivityDto::of).map(HttpResponse::ok).orElseGet(HttpResponse::notFound);
    }

    @Get("/{id}/route")
    public HttpResponse<Route> route(long id) {
        return activityStore.route(id).map(HttpResponse::ok).orElseGet(HttpResponse::notFound);
    }

    @Serdeable
    public record ActivityList(List<ActivityDto> activities, ActivitySearchResult.Totals totals) {
    }
}
