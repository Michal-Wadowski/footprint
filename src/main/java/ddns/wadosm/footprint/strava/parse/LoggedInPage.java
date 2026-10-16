package ddns.wadosm.footprint.strava.parse;

/**
 * What every logged-in Strava page offers: whose session it is and the CSRF token for the page's own JSON calls.
 */
public record LoggedInPage(long athleteId, String csrfToken) {

    @Override
    public String toString() {
        return "LoggedInPage[" + athleteId + "]";
    }
}
