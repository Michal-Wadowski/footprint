package ddns.wadosm.footprint.strava.http;

/**
 * A request was not sent because the outbound policy forbids it (kill switch, unconfirmed block). Not a Strava error.
 */
public class OutboundRefusedException extends RuntimeException {

    public OutboundRefusedException(String reason) {
        super(reason);
    }
}
