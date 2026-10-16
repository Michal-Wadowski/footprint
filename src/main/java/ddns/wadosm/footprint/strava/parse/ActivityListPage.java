package ddns.wadosm.footprint.strava.parse;

import java.util.List;
import java.util.Map;

/**
 * @param rawModels JSON of each listed activity by id, kept as its raw payload
 */
public record ActivityListPage(int page, int perPage, int total, List<ListedActivity> activities, Map<Long, String> rawModels) {
}
