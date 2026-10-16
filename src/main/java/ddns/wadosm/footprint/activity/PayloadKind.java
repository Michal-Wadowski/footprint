package ddns.wadosm.footprint.activity;

/**
 * Source documents kept next to parsed data, so a parser fix can be applied without fetching again.
 */
public enum PayloadKind {
    STRAVA_LIST_ITEM,
    STRAVA_PAGE,
    STRAVA_STREAMS_LATLNG,
    STRAVA_STREAMS_OTHER,
    EXPORT_CSV_ROW,
    EXPORT_GPX
}
