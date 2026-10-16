package ddns.wadosm.footprint.activity;

public enum ActivitySource {
    /** Official "Download your data" export: no privacy flags, offset from the configured zone. */
    EXPORT,
    /** Mirrored from strava.com with the session. */
    STRAVA
}
