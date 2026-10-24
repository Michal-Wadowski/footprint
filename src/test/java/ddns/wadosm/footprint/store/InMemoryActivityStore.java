package ddns.wadosm.footprint.store;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.activity.Route;
import ddns.wadosm.footprint.calories.Calories;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Store for service tests; search supports text and type filters with date order only.
 */
public class InMemoryActivityStore implements ActivityStore {

    private final Map<Long, Activity> activities = new LinkedHashMap<>();
    private final Map<Long, Route> routes = new LinkedHashMap<>();
    private final Map<String, RawPayload> payloads = new LinkedHashMap<>();
    private int saves;

    @Override
    public Optional<Activity> find(long id) {
        return Optional.ofNullable(activities.get(id));
    }

    @Override
    public Map<Long, Activity> find(Collection<Long> ids) {
        return ids.stream().filter(activities::containsKey).collect(Collectors.toMap(id -> id, activities::get));
    }

    @Override
    public List<Activity> all() {
        return activities.values().stream().sorted(Comparator.comparing(Activity::startTime).reversed()).toList();
    }

    @Override
    public ActivitySearchResult search(ActivityQuery query) {
        List<String> words = SearchText.words(query.text());
        List<Activity> matches = all().stream()
                .filter(activity -> words.stream().allMatch(SearchText.normalize(activity.name() + " " + activity.description())::contains))
                .filter(activity -> query.sportTypes().isEmpty() || query.sportTypes().contains(activity.sportType()))
                .toList();
        return new ActivitySearchResult(matches.stream().skip(query.offset()).limit(query.limit()).toList(),
                new ActivitySearchResult.Totals(matches.size(), matches.stream().mapToDouble(Activity::distanceMeters).sum(),
                        matches.stream().mapToLong(Activity::movingSeconds).sum(),
                        matches.stream().mapToDouble(activity -> activity.calories().flatMap(Calories::kcal).orElse(0.0)).sum()));
    }

    @Override
    public List<String> sportTypes() {
        return activities.values().stream().map(Activity::sportType).distinct().sorted().toList();
    }

    @Override
    public Optional<Route> route(long activityId) {
        return Optional.ofNullable(routes.get(activityId));
    }

    @Override
    public Map<Long, Integer> routeSpans(Collection<Long> activityIds) {
        return activityIds.stream()
                .map(routes::get)
                .filter(route -> route != null && !route.time().isEmpty())
                .collect(Collectors.toMap(Route::activityId, route -> route.time().getLast() - route.time().getFirst()));
    }

    @Override
    public List<RawPayload> payloads(long activityId) {
        return payloads.values().stream().filter(payload -> payload.activityId() == activityId).toList();
    }

    @Override
    public void save(List<ActivityBundle> bundles) {
        saves++;
        bundles.forEach(bundle -> {
            long id = bundle.activity().id();
            activities.put(id, bundle.activity());
            bundle.route().ifPresentOrElse(route -> routes.put(id, route), () -> routes.remove(id));
            bundle.payloads().forEach(payload -> payloads.put(id + ":" + payload.kind(), payload));
        });
    }

    @Override
    public void update(List<Activity> updated) {
        updated.forEach(activity -> activities.put(activity.id(), activity));
    }

    @Override
    public void updateCalories(Map<Long, Calories> calories) {
        calories.forEach((id, value) -> activities.computeIfPresent(id, (key, activity) -> activity.withCalories(value)));
    }

    public int saves() {
        return saves;
    }

    public List<RawPayload> allPayloads() {
        return new ArrayList<>(payloads.values());
    }
}
