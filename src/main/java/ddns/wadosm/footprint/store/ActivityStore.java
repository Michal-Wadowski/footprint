package ddns.wadosm.footprint.store;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.activity.Route;
import ddns.wadosm.footprint.calories.Calories;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ActivityStore {

    Optional<Activity> find(long id);

    Map<Long, Activity> find(Collection<Long> ids);

    List<Activity> all();

    ActivitySearchResult search(ActivityQuery query);

    List<String> sportTypes();

    Optional<Route> route(long activityId);

    List<RawPayload> payloads(long activityId);

    /**
     * Seconds from the first to the last point of each stored route, without reading the routes themselves.
     */
    Map<Long, Integer> routeSpans(Collection<Long> activityIds);

    /**
     * Upserts activities with their routes and payloads (by Strava id, so writing again never duplicates).
     */
    void save(List<ActivityBundle> bundles);

    /**
     * Updates only the listed values from "My Activities" (name, type, ...) of activities already stored.
     */
    void update(List<Activity> activities);

    void updateCalories(Map<Long, Calories> calories);
}
