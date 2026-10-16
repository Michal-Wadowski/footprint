package ddns.wadosm.footprint.strava.session;

/**
 * What the Session page keeps from a pasted request.
 */
public record PastedRequest(Cookies cookies, String userAgent, String acceptLanguage) {

    @Override
    public String toString() {
        return "PastedRequest[" + cookies + "]";
    }
}
