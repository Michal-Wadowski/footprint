package ddns.wadosm.footprint.strava.parse;

/**
 * The markers common to every activity page layout (Run/Walk and Ride differ in everything else, docs/research.md §3).
 */
public record ActivityPage(LoggedInPage loggedIn, long activityId, String sportType, boolean hasStreams, int privacyZones) {
}
