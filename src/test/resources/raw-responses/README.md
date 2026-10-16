# Raw responses

Real Strava responses and export files captured on 2026-10-16 (docs/research.md), anonymised by a one-off script:

- HTML pages are trimmed to what the parsers read: the `<html>` tag, title, csrf meta tags and the inline scripts with
  `CurrentAthlete`, `PageView`, `privacyZones` and `pageView.activity().set(...)`. Segment efforts (street names) and
  everything else are dropped.
- Names, avatars, static map URLs and location are replaced; CSRF and form tokens are `TEST-CSRF-TOKEN` /
  `TEST-FORM-TOKEN`.
- Every coordinate is shifted by a fixed, undisclosed offset, so routes keep their shape and
  distances but not their place.
- `export/activities.csv` keeps the original Polish header and five rows (one per activity type) with descriptions
  removed; the first row's description is made up to exercise CSV quoting. GPX files keep their first 40 points.

The originals stay in the gitignored `.footprint/captures` and `.footprint/probes` directories.

| File | Request |
|---|---|
| `strava/training-page.html` | `GET /athlete/training` |
| `strava/training-activities-page-1.json` | `GET /athlete/training_activities` (page 1) |
| `strava/activity-{walk,ride,run}-<id>.html` | `GET /activities/<id>` |
| `strava/streams-<kind>-<id>-latlng.json` | `GET /activities/<id>/streams?stream_types[]=resting,latlng,privacy` |
| `strava/streams-<kind>-<id>-other.json` | `GET /activities/<id>/streams?stream_types[]=resting,altitude,heartrate,…` |
