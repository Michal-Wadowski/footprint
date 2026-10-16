package ddns.wadosm.footprint.strava;

/**
 * Why a sync failed; decides what the app does next (docs/research.md §10.2).
 */
public enum ErrorCategory {
    /** Strava no longer accepts the session: a new one has to be pasted. */
    SESSION_EXPIRED,
    /** Strava answered in a way that may mean it noticed us: nothing is sent until confirmed by hand. */
    CHALLENGED,
    RATE_LIMITED,
    /** A response no longer has the structure the parsers expect. */
    SCHEMA_CHANGED,
    NETWORK,
    UNEXPECTED;

    public boolean blocksUntilConfirmed() {
        return this == CHALLENGED;
    }

    public boolean needsNewSession() {
        return this == SESSION_EXPIRED;
    }
}
