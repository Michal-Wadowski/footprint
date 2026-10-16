package ddns.wadosm.footprint.sync;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Addresses exactly as the web UI requests them (docs/research.md §2, §3).
 */
final class StravaPaths {

    static final String ORIGIN = "https://www.strava.com";
    static final String DASHBOARD = ORIGIN + "/dashboard";
    static final String TRAINING = "/athlete/training";
    static final String TRAINING_URL = ORIGIN + TRAINING;
    static final String LATLNG_STREAMS = "resting,latlng,privacy";
    static final String OTHER_STREAMS = "resting,altitude,heartrate,cadence,temp,distance,grade_smooth,time,grade_adjusted_distance";
    private static final String LIST = "/athlete/training_activities?keywords=&sport_type=&tags=&commute=&private_activities="
            + "&trainer=&gear=&search_session_id=%s&new_activity_only=false";
    private static final String NEXT_PAGE = "&page=%d&per_page=%d";
    private static final String STREAM_TYPE = "stream_types%5B%5D=";
    private static final int FIRST_PAGE = 1;

    private StravaPaths() {
    }

    // The page itself asks for page 1 without paging parameters
    static String list(UUID searchSession, int page, int perPage) {
        String path = LIST.formatted(searchSession);
        return page == FIRST_PAGE ? path : path + NEXT_PAGE.formatted(page, perPage);
    }

    static String activity(long id) {
        return "/activities/" + id;
    }

    static String activityUrl(long id) {
        return ORIGIN + activity(id);
    }

    // "_" is jQuery's cache buster: the request time in milliseconds
    static String streams(long id, String types, long nowMillis) {
        return activity(id) + "/streams?" + Arrays.stream(types.split(","))
                .map(type -> STREAM_TYPE + type)
                .collect(Collectors.joining("&")) + "&_=" + nowMillis;
    }
}
