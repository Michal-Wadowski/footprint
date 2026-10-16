package ddns.wadosm.footprint.strava.http;

import java.util.Optional;

/**
 * Asked before every single request to Strava, so a kill switch or a block applies even in the middle of a run.
 */
public interface OutboundPolicy {

    /**
     * @return why requests are not allowed now, empty when they are
     */
    Optional<String> refusal();
}
