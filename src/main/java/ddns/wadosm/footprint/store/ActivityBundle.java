package ddns.wadosm.footprint.store;

import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.activity.Route;

import java.util.List;
import java.util.Optional;

/**
 * Everything written for one activity: the parsed data and the sources it was parsed from.
 */
public record ActivityBundle(Activity activity, Optional<Route> route, List<RawPayload> payloads) {
}
