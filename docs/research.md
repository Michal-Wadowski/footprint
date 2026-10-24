# Footprint — research

Personal mirror of my own Strava activities, read with my own browser session (no official API).
Status: **Phase 1 — findings ready for review.** Sections 2–8 are based on a Firefox 146 HAR captured 2026-10-16
(dashboard → My Activities, pages 1–2 → one activity page), a second HAR (list pages 2–3), the official export
`export_82817124.zip` of the same day, and 4 live probes made with curl on 2026-10-16 (§9).
Secrets are redacted; coordinates are masked. Anything not confirmed by those captures is marked **UNCONFIRMED**.

## 1. Existing project and machine conventions

Decision (2026-10-16): Footprint is a **separate application** in `/home/michal/IdeaProjects/minipc-projects/footprint` that copies the
stack and conventions of `dziennik` (`/home/michal/IdeaProjects/minipc-projects/dziennik`), rather than a feature inside it. dziennik is
Librus-specific; keeping them apart means a Strava block or a Strava-related bug can never affect the Librus sync, and
each deploys on its own.

### 1.1 dziennik stack

| Area | What dziennik does | Footprint reuses |
|---|---|---|
| Build | Maven wrapper, `micronaut-parent` 5.2.2, Java 25 (`release 25`), `jar` packaging, AOT off, surefire excludes tags `live,original` | Same `pom.xml` shape, groupId `ddns.wadosm` |
| Annotation processing | Lombok **before** Micronaut processors (explicit `annotationProcessorPaths`) | Same |
| HTTP server | Netty, `@Controller` JSON API under `/api/**`, `@ExecuteOn(BLOCKING)` for blocking work | Same |
| HTTP client | Micronaut declarative `HttpClient` per host configured in `micronaut.http.services.*`, `follow-redirects: false` (redirects are meaningful), non-2xx returned as a value instead of thrown (`LibrusHttp`) | Same pattern: `StravaHttp` returning a `StravaResponse(status, body, setCookies, location, contentType)` |
| Browser-like requests | `BrowserRequests` builds Firefox-like headers (`navigate`, `xhrGet`, `apiGet`) | Headers **copied from the pasted cURL** instead of hard-coded, so they match my real browser |
| Cookies | `Cookies` record: merges `Set-Cookie` (last wins), renders `Cookie` header | Same record, extended with expiry attributes if research shows they matter |
| Session store | `FileSessionStore`: JSON file, written to temp + atomic move, POSIX `rw-------` | Same, file under `/data` volume |
| HTML parsing | jsoup | jsoup (for HTML pages / embedded JSON, if needed) |
| JSON | `micronaut-serde-jackson`, `@Serdeable` records | Same |
| Persistence | MongoDB 7.0.3 on minipc (`mongodb-service`), `micronaut-mongo-sync`, documents keyed by a stable id with the model as JSON under `data`, a `changes` collection | Same driver, own database `footprint` (`footprint_dev` locally) |
| Migrations | **None** — Mongo, schema in code. Indexes created at startup | Indexes (incl. a text index for search) ensured at startup; documents carry a `schemaVersion` so a reparse can upgrade them |
| Scheduling | `@Scheduled(initialDelay, fixedDelay)` on a bean guarded by `@Requires(property = "dziennik.sync.enabled")`; tests never fetch | Same guard; jitter added in the runner (Micronaut `@Scheduled` has no jitter) |
| Concurrency | `SyncRunner` holds a `ReentrantLock`; manual "Odśwież" goes through the same runner | Same runner, but `tryLock` so a manual sync during a scheduled one reports "already running" instead of queueing a second Strava run |
| Configuration | `application.yml` + `application-local.yml` / `application-minipc.yml`; secrets via `MICRONAUT_CONFIG_FILES` (local `.librus/secrets.yml`, minipc Docker secret) | Same, local secrets dir `.footprint/` (gitignored) |
| Time | `Clock` bean (`ClockFactory`), `TZ=Europe/Warsaw` in container | Same |
| Frontend | Static vanilla-JS ES-module SPA in `src/main/resources/public`, relative URLs (works under `/dziennik/`), state in URL hash, Polish UI, `node --test` for pure JS modules | Same approach, Polish UI; Leaflet + OSM tiles loaded from a CDN with pinned version |
| Auth | **None in the app.** nginx: LAN (192.168.0.0/24, Docker 172.16/12) without password; the public HTTPS address behind basic auth (`auth.inc`, `satisfy any`) | Same convention (confirmed with user). Session API is write-only and never echoes cookies |
| Tests | JUnit 5 + Mockito + AssertJ, no Micronaut context for unit tests; anonymised fixtures in `src/test/resources/raw-responses/`, originals in gitignored `raw-responses/original/`; `@Tag("live")` tests hit the real service and are excluded by default | Same layout and tags |
| Logging | Logback console, request bodies never logged, cookies only at TRACE | Cookies/tokens **never** logged at any level; a `Redactor` scrubs errors, stored raw payloads and notifications |

### 1.2 minipc deployment

- `deploy/deploy-minipc.sh`: `./mvnw -q package` locally → copies jar + `deploy/Dockerfile` to
  `/mnt/minipc/home/michal/docker/<app>-build/` → `ssh minipc "cd ~/docker && docker compose up -d --build <service>"`
  → `nginx -t && nginx -s reload` → polls `/health`.
- Dockerfile: `eclipse-temurin:25-jre`, `-Xmx384m -XX:+UseSerialGC`, port 8080. minipc itself has no JDK.
- `~/docker/docker-compose.yml`: service runs as `user: "1000:1000"`, state volume `/mnt/data/<app>:/data`, Docker
  secrets from `~/.secrets/*` (mode 600), env `MICRONAUT_ENVIRONMENTS=minipc`, `MICRONAUT_CONFIG_FILES=/run/secrets/<app>.yml`,
  `TZ=Europe/Warsaw`, host port 809x (next free: **8093**).
- nginx: routes only in `~/docker/nginx.conf.d/routes.inc` (shared by LAN and TLS listeners); dziennik pattern is
  `location = /dziennik { return 301 /dziennik/; }` + `location /dziennik/ { proxy_pass http://dziennik-service:8080/; }`.
- Welcome page: static `~/docker/welcome-service/index.html`, one `<a class="card">` per app with a live-probe dot,
  grouped under `<h2>` sections.
- Backups of shared config are made as `*.pre-<change>-<timestamp>.bak` before edits.

### 1.3 Notifications

`slack-msg` is a Python (conda) script on the development machine only, posting with a bot token via
`chat.postMessage`. In containers, `monitor-service` already posts to Slack directly with the `slack_token` Docker secret
(channel `#ai`). Footprint reimplements the sending part in Java (Micronaut HTTP client → `https://slack.com/api/chat.postMessage`)
with the token and channel passed as secrets/config (decision 2026-10-16).

### 1.4 Planned additions (not in dziennik)

| Need | Choice | Why |
|---|---|---|
| Bulk export import (ZIP, GPX/TCX/FIT, gz) | JDK `java.util.zip`; GPX/TCX via JDK StAX; FIT via **Garmin FIT SDK** (`com.garmin:fit`, Maven Central) | No custom binary parser; only added if the export actually contains FIT files (_pending: export structure_) |
| Polyline decoding | Small in-house decoder (≈30 lines) | Only if research shows routes come as encoded polylines |
| Map | Leaflet (pinned CDN version) + OSM tiles | Requested |

## 2. Listing activities

Evidence: HAR entries 139 (page), 187 (page 1), 221 (page 2).

The "My Activities" page `GET /athlete/training` is server-rendered HTML (title `My Activities | Strava`) whose table is
filled by a Backbone collection with an XHR:

```
GET https://www.strava.com/athlete/training_activities
    ?keywords=&sport_type=&tags=&commute=&private_activities=&trainer=&gear=
    &search_session_id=<uuid>&new_activity_only=false[&page=2&per_page=20]
Accept: text/javascript, application/javascript, application/ecmascript, application/x-ecmascript
X-Requested-With: XMLHttpRequest
X-CSRF-Token: <csrf-token meta of /athlete/training>
Referer: https://www.strava.com/athlete/training
→ 200 application/json; charset=utf-8
```

- `search_session_id` is generated in the browser (`Strava.Util.UuidGenerator.newUuid()` in the page script) — we
  generate a fresh UUID per sync run, like a page load does.
- Page 1 is requested **without** `page`/`per_page`; page 2 with `page=2&per_page=20`. Response carries
  `page`, `perPage` (20), `total` (1247 — equal to the number of activities in the export).
- Order: newest first by `start_time` (verified on 40 models).

Fields of each `models[]` element (all 40 observed have the same shape):

| Field | Type | Example / note |
|---|---|---|
| `id`, `id_str` | int, string | 20610717098 |
| `name`, `description` | string | description is `""` when empty |
| `sport_type`, `display_type`, `activity_type_display_name` | string | `Run`, `Walk`, `Ride` (English, independent of UI language) |
| `start_time` | string | `2026-10-16T15:25:20+0000` — **UTC** |
| `start_date_local_raw` | int | local wall time encoded as epoch seconds (here UTC+2 → Europe/Warsaw CEST) — gives the activity's UTC offset |
| `distance_raw` | float, m | 9807.2 |
| `moving_time_raw`, `elapsed_time_raw` | int, s | 3554, 3761 |
| `elevation_gain_raw` | float, m | 4.28947 |
| `has_latlng`, `trainer`, `commute`, `private`, `flagged` | bool | |
| `visibility` | string | `everyone` |
| `hide_heartrate`, `hide_power` | bool | |
| `suffer_score`, `bike_id`, `athlete_gear_id`, `selected_tag_type` | null in all samples | no type evidence → treated as optional |
| `static_map`, `activity_url`, `tags`, `twitter_msg`, … | | not used |

Missing from the list: heart rate, calories, cadence, speed, route. Formatted strings (`distance`, `moving_time` …)
are display values and are ignored in favour of the `*_raw` fields.

## 3. Activity details and route

Evidence: HAR entries 226 (page), 296 and 297 (streams) for activity 20202853836 (Walk, recorded with the Strava app).

**Option A — activity page `GET /activities/{id}`** (HTML, 125 kB). Data lives in inline scripts, not in JSON blobs:

- `pageView.activity().set({ distance: 8268.2, elev_gain: …, moving_time: 4599, calories: 726.0, trainer: false,
  workout_type: 0, use_timer_time: false, avg_speed: …, avg_hr: null, avg_temp: null, avg_cadence: 59.8906, … })` —
  a **JavaScript object literal** (unquoted keys), not JSON; parsing needs a small tolerant key/value extractor.
- `new Strava.Labs.Activities.Pages.RunPageView(<id>, 'Walk', factory)` — activity id and type.
- `var privacyZones = [];`, `.isOwner(true)`, `.usePrivacyStream(true)`, `.hasStreams(true)`, `.mbr([[lat,lng],[lat,lng]])`.
- HTML stats block (Steps, Calories, device "Strava App").
- Page also contains the `csrf-token` meta used by the streams XHR.

**Run page (live probe N1, activity 20610717098) is identical in structure to the Walk page**: `RunPageView(<id>, 'Run',
factory)`, `RunViewFactory`, the same `set({…})` keys. Walk and Run share one page view.

**Ride page (live probe R1, activity 19910568199, 2026-10-16) is structurally different:**

| | Walk 20202853836 | Ride 19910568199 |
|---|---|---|
| page view | `Strava.Labs.Activities.Pages.RunPageView(<id>, 'Walk', factory)` | `…Pages.RidePageView(<id>, 'Ride', factory)` |
| factory | `RunViewFactory` | `RideViewFactory` |
| `set({…})` keys | distance, elev_gain, moving_time, **calories**, trainer, workout_type, use_timer_time, avg_speed, **avg_hr**, avg_temp, **avg_cadence**, speedUnit, activityAthleteId | distance, elev_gain, moving_time, **kilojoules**, startDateLocal, **avgWatts** (estimated), trainer, speedUnit, **ftp**, activityAthleteId, **athleteWeight** |
| `privacyZones` | `[]` | `[]` |

So stats keys depend on the activity type, and other types (Hike, Canoeing — not captured) may bring further variants. Decision:
**nothing type-specific is taken from the page.** The page is fetched (as the browser does before the streams) only for
the markers common to both: `logged_in:true` + athlete id, `csrf-token` meta, `…PageView(<id>, '<type>', …)` matching the
requested id, `privacyZones`. All stats come from the list JSON; average/max HR are computed from the `heartrate` stream
when present. The page is still kept as a raw payload.

**Option B — streams XHR** (what the page itself calls right after load, two requests):

```
GET /activities/{id}/streams?stream_types[]=resting&stream_types[]=latlng&stream_types[]=privacy&_=<ms timestamp>
GET /activities/{id}/streams?stream_types[]=resting&stream_types[]=altitude&stream_types[]=heartrate
    &stream_types[]=cadence&stream_types[]=temp&stream_types[]=distance&stream_types[]=grade_smooth
    &stream_types[]=time&stream_types[]=grade_adjusted_distance&_=<ms timestamp>
Accept: text/javascript, …; X-Requested-With: XMLHttpRequest; X-CSRF-Token: <meta of the activity page>
Referer: https://www.strava.com/activities/{id}
→ 200 application/json: {"latlng":[[lat,lng],…], "privacy":[2,…], "resting":[false,…]}  (136 kB)
                         {"altitude":[…], "cadence":[…], "distance":[…], "time":[…], …}  (219 kB)
```

- All arrays have equal length (4570). `time` is seconds from start, `distance` metres.
- **Streams that have no data are omitted from the response** (`heartrate`, `temp` were requested but absent). So
  "no HR" = missing key, not null.

**Option C — GPX export** (`/activities/{id}/export_gpx`): **not observed** in the capture (the UI did not call it), so
it is not used — calling it would be a request a normal page view never makes.

Comparison, verified on activity 20202853836:

| | List JSON | Activity page | Streams | Export GPX |
|---|---|---|---|---|
| type, name, start, elapsed/moving, distance, elevation gain | ✔ | partial | – | partial (no moving time) |
| description | ✔ | ✔ | – | – |
| calories (Strava's — **not used**, see §10.3) | – | ✔ | – | – (CSV ✔) |
| avg HR / cadence | – | type-dependent (Walk ✔, Ride ✗) | per point | per point (`gpxtpx:hr`, `gpxtpx:cad`) |
| route lat/lng | – | bounding box | ✔ all 4570 points | ✔ the same 4570 points (0.0 m difference first/last) |
| altitude, time per point | – | – | ✔ | ✔ (`ele`, `time`) |
| privacy flag per point | – | – | ✔ | – |

Decision: per new activity fetch **page + the two streams requests** — exactly what the browser does on viewing it.
The list supplies all summary stats; the page supplies the CSRF token for the streams and confirms the session;
streams supply the route and the HR series (average/max HR computed from it). Strava's calories are ignored (decision 2026-10-16) — they stay only inside the raw
page payload.

## 4. Session mechanics

Evidence: request `Cookie` headers of all 30 `www.strava.com` requests, hashed per value to detect changes.

- Cookies sent: `_strava4_session`, `sp`, `CookieConsent`, `_currentH`, `_sp_ses.*`, `_sp_id.*`, and Google analytics
  (`_ga*`, `_gcl_au`). Only `_strava4_session` is a plausible authentication cookie; the rest are consent/analytics.
  **UNCONFIRMED** that `_strava4_session` alone suffices (would need a deliberately stripped request). Design: store and
  send **all** cookies from the pasted request, as the browser does.
- **No `Set-Cookie` from `www.strava.com`** in the whole 4.5-minute capture (incl. a 302 `/` → `/dashboard`).
  `_strava4_session` value was identical in all 30 requests — no rotation observed during normal use.
  Only `c.strava.com` (Snowplow analytics) re-sets `sp` (expires +1 year). The `_ga*`/`_sp_id` values change because the
  browser's JS rewrites them; that does not apply to us.
- Design: still merge any `Set-Cookie` received (defensive), persist atomically, mode 600.
- **Lifetime:** Firefox shows `_strava4_session` with Expires = **Session** (no `Expires`/`Max-Age`; the probe's
  `Set-Cookie` confirms: `domain=strava.com; path=/; secure; HttpOnly`, nothing else). So the browser drops it on exit,
  but the *server-side* lifetime is unknown and can't be read from the cookie. Consequence: expiry can only be detected
  from responses, never predicted; the app records "session pasted at" and "last successful use" to learn it over time.
- **Logged-out presentation (confirmed by live probes P3, P4, no cookies):**
  - HTML `GET /athlete/training` → **`301`**, `Location: https://www.strava.com/login`, empty body.
  - XHR `GET /athlete/training_activities` → **`401`**, `content-type: text/javascript`, empty body.
  - Both answer with `Set-Cookie: _strava4_session=<new anonymous session>`. **Cookies from a rejected response must not
    be saved**, otherwise the stored session would be overwritten by an anonymous one.
- Logged-in markers confirmed on every HTML page (browser and P1): `<html class='logged-in …'>`,
  `new Strava.Models.CurrentAthlete({"id":82817124,"logged_in":true,…})` and the `csrf-token` meta. A page is accepted
  only if it has `logged_in:true` **and** the athlete id equals the configured one.
- Logged-in pages contain the words "challenge" (menu item *Challenges*) and "blocked" (Snowplow/ad-blocker comments) —
  identical counts in browser and probe. Challenge detection therefore must be structural (status, redirect target,
  missing markers), **not** keyword based.
- Infrastructure: responses come from CloudFront (`x-amz-cf-pop: WAW51`) → `istio-envoy`.

## 5. CSRF

- Lives in `<meta name="csrf-token" content="…">` (86 chars) together with `<meta name="csrf-param" …>` on every HTML page.
- **Changes on every page load** (3 page loads → 3 distinct tokens) and each XHR carries the token of the page that
  issued it (hash-verified: dashboard XHRs ↔ dashboard meta, list XHRs ↔ `/athlete/training` meta, streams ↔ activity page meta).
- No CSRF cookie exists; it is tied to the server-side session.
- The browser sends `X-CSRF-Token` even on these read-only GETs. Whether the server *requires* it on GET is
  **UNCONFIRMED** and does not matter: we always load the HTML page first (as the browser does) and send its token.
  Never stored, never hard-coded.

## 6. Plain HTTP vs headless browser

Evidence for plain HTTP:

- Everything needed is in the first HTML response (stats, CSRF, logged-in marker) or in plain JSON XHRs.
- No bot-protection vendor in the capture: no DataDome / PerimeterX / Akamai Bot Manager / Cloudflare / Kasada cookies,
  headers or scripts on `www.strava.com`, no captcha markup (the only "Akamai" hits are Cookiebot's CDN). No JS
  challenge was involved in loading the pages.
- No `Set-Cookie` rotation that would require running page JavaScript.

Against Playwright: a headless Chromium (~400 MB image, hundreds of MB RAM) on minipc whose other JVMs run with
384 MB heaps; it also loads analytics, maps (16 MB WASM, tiles) — far more requests than needed.

Decision: **plain HTTP replay**, with the User-Agent and Accept-Language copied from the pasted request — **confirmed**
by live probes P1/P2 (curl, HTTP/2, cookies from the HAR, CSRF from P1's meta): `My Activities` page logged in, list JSON
with the same newest id (20610717098) and `total` 1247 as the browser. No `Set-Cookie` on either. If replay ever gets a
challenge, the app stops — it does not escalate to a browser.

## 7. Privacy zones / hidden start-end

- My account: `privacyZones = []` on the page, `privacy_zones.csv` has only a header → no privacy zones.
- Yet the `privacy` stream marks the first 62 points (0–203 m) and last 116 points (8077–8268 m) with `2`, the rest with
  `0` — Strava's "hide start/end of activity" map setting. The hidden length varies per activity and per end (Ride
  225 / 195 m, Run 111 / 317 m), so it must be read from the stream, never assumed as a fixed distance.
- As the owner, `latlng` still contains **every point**, including the hidden ones; the export GPX contains the same full
  track. So privacy settings remove nothing from what we receive for my own activities.
- Design: store the per-point privacy flag; the map shows the full route, with the hidden parts drawn differently.

## 8. Bulk export ZIP

`export_82817124.zip` (85 MB, 1 GB unpacked, 1327 files):

- `activities.csv` — 1247 rows (= `total` of the list endpoint), 103 columns.
- `activities/<activity id>.gpx` — **one plain GPX per activity, all 1247**; no `.fit`, `.tcx`, or `.gz` in this export.
  The importer still accepts `.gpx.gz` / `.tcx(.gz)`; `.fit` is rejected with a clear message (no FIT SDK dependency
  until a FIT file actually appears).
- `media/*.jpg` (12, referenced by the `Media` column), plus account CSVs (`profile.csv` with `Płeć`, `Waga`;
  `privacy_zones.csv`, `visibility_settings.csv`, …) — not imported.

**`activities.csv` is localised to the account language (Polish):**

- Headers are Polish and **five names repeat** (`Czas całkowity`, `Dystans`, `Maksymalne tętno`, `Względny wysiłek`,
  `Aktywność w ramach dojazdu`): the first copy is a display value, the second the raw number. Columns are therefore
  mapped **by position**, and the importer validates the full header row against the expected one before importing.
  An English export would have different headers → explicit "unsupported export layout" error, not silent misparsing.
- `Data aktywności`: `16 paź 2026, 15:25:20` — Polish month abbreviations, **UTC** (equals `start_time` of the list
  endpoint and `<metadata><time>…Z` of the GPX).
- `Rodzaj aktywności` is localised: `Spacer` (709), `Jazda` (461), `Bieganie` (61), `Wędrówka` (15), `Kanadyjka` (1);
  mapped to `sport_type` Walk / Ride / Run / Hike / Canoeing. The GPX `<type>` (`walking`, `cycling`, `running`,
  `hiking`, `Canoeing`) is cross-checked.
- Display columns use decimal comma (`9,80`); raw columns use dot (`9807.2`). Only raw columns are used.

Columns used (index → field): 0 id, 1 start (UTC), 2 name, 3 type, 4 description, 12 file name, 15 elapsed s,
16 moving s, 17 distance m, 18 max speed m/s, 19 avg speed m/s, 20 elevation gain m, 28/29 max/avg cadence,
30/31 max/avg HR, 34 Strava kcal (reference), 85 steps. Fill rates: description 13/1247, cadence 575, **HR 0**,
kcal 1238; no activity is GPS-less.

GPX (all 1247 scanned): `trkpt` with `ele`, `time`, and for 575 files `gpxtpx:cad`; **no HR anywhere**; 261–26348
points per file; no empty tracks.

Mapping to the model: CSV row + GPX track ≈ list JSON + streams (same id, same UTC start, same raw numbers — checked on
20202853836: distance 8268.2 m, moving 4599 s, elapsed 4942 s, kcal 726 in both sources). The export does **not**
carry the privacy flag or the UTC offset; the offset is derived from the zone `Europe/Warsaw` (config) for imported rows.

## 9. Live verification (2026-10-16, approved)

Ten sequential GETs with curl, 5–8 s apart, from the development machine (P1–P4, R1–R3, N1–N3, each batch approved):

| # | Request | Result |
|---|---|---|
| P1 | `GET /athlete/training`, stored cookies | `200` HTML, `My Activities`, `logged_in:true`, new CSRF token, no `Set-Cookie` |
| P2 | `GET /athlete/training_activities` page 1, cookies + P1's token | `200` JSON, 20 models, newest 20610717098, total 1247, no `Set-Cookie` |
| P3 | `GET /athlete/training`, no cookies | `301` → `/login`, empty body, `Set-Cookie` anonymous `_strava4_session` |
| P4 | `GET /athlete/training_activities`, no cookies | `401`, `text/javascript`, empty body, `Set-Cookie` anonymous `_strava4_session` |
| R1 | `GET /activities/19910568199` (Ride) | `200` HTML, `RidePageView`, different stats keys (§3) |
| R2, R3 | both streams requests of R1, with R1's token | `200` JSON, 5971 points, no `heartrate`; hidden start/end ≈ 225 m / 195 m |
| N1 | `GET /activities/20610717098` (Run) | `200` HTML, `RunPageView`, same keys as Walk |
| N2, N3 | both streams requests of N1 | `200` JSON, 3659 points, no `heartrate`; hidden start/end ≈ 111 m / 317 m |

Still open:

- Whether `_strava4_session` alone suffices — irrelevant, all pasted cookies are sent.
- Ride and Run pages: **resolved** by probes R1–R3 and N1–N3 (all `200`, no `Set-Cookie`), see §3. Hike/Canoeing
  pages not captured — harmless, only the common markers are read from any page.
- What an expired (rather than absent) session and a challenge look like. Assumed: like P3/P4 for expiry; anything
  else unexpected → `CHALLENGED`.

## 10. Proposed architecture (Phase 2)

### 10.1 Sync run (request footprint)

Per run, strictly sequential, random 3–8 s pause between requests, hard cap 20 requests:

1. `GET /athlete/training` (navigation) → assert logged in as athlete 82817124, take CSRF token.
2. `GET /athlete/training_activities` page 1 → compare with the store:
   - unknown id → **new**; known id with changed list fields (name, description, type) → **changed**
     (updated from the list alone, no detail fetch); known id with a changed start, distance or times → track **cropped**
     on Strava, refetched like a new one (step 3, within the same per-run limit);
   - fetch page 2 (max 3 pages) only if every activity on the current page was new.
3. For each new activity, oldest first, max 5 per run: `GET /activities/{id}` → 2 streams XHRs.

Typical run with one new activity: 5 requests, every 6 h ± 30 min (configurable). History is never refetched: it comes
from the export.

Writes happen only after every response of an activity validated: an activity is upserted (by Strava id) only when
list + page + streams all parsed; raw payloads (redacted, gzipped) are stored with it.

### 10.2 Error categories and states

| Category | Trigger | Effect |
|---|---|---|
| `SESSION_EXPIRED` | 3xx to `https://www.strava.com/login` (P3), 401 on XHR (P4), 200 HTML without `logged_in:true` | sync paused until a new session is pasted |
| `CHALLENGED` | 403, any 3xx except to `/login`, logged in as a different athlete, second 429 in a run, HTML where JSON expected | **all** outbound requests blocked until I confirm in the UI |
| `RATE_LIMITED` | single 429 | backoff (honour `Retry-After`, else 60 s → 120 s), then stop the run |
| `SCHEMA_CHANGED` | response fails validation | run aborted, nothing written, redacted raw response kept |
| `NETWORK` | IO/timeout, 5xx after 3 tries with exponential backoff | retried next run; notified after 3 consecutive runs |
| `UNEXPECTED` | anything else | notified |

Kill switch (settings) short-circuits the HTTP layer itself, so no code path can reach Strava while it is on.

### 10.3 Modules (package `ddns.wadosm.footprint`)

- `strava.session` — `CurlParser` (cURL / raw request → cookies + UA + Accept-Language), `StravaSession`,
  `FileSessionStore` (mode 600, atomic), `Redactor`.
- `strava.http` — `StravaHttp` (one client, `follow-redirects: false`, non-2xx as value), `StravaRequests`
  (navigation/XHR headers from the session), `Throttle` (delay, backoff, per-run cap, kill switch), `ResponseClassifier`.
- `strava.parse` — `TrainingPageParser`, `ActivityListParser`, `ActivityPageParser` (common markers only),
  `StreamsParser`; each validates an explicit schema and throws `SchemaMismatchException` listing what didn't match.
- `export` — `ExportImporter` (streaming ZIP, header-validated CSV by position, Polish dates/types, StAX GPX).
- `activity` — `Activity`, `Route` records, `ActivityStore` (Mongo: `activities` with text index on name+description,
  `routes`, `raw_payloads`).
- `calories` — Strava's own calories are **not** used or shown (decision 2026-10-16). `CalorieFormulas` + `MetTable`
  in one documented place: HR-based (Keytel et al. 2005: sex, age, weight,
  avg HR, duration) when HR exists, else MET (2024 Compendium, by sport type and speed band) × weight × moving hours,
  with the MET corrected by the person's resting metabolic rate (Mifflin-St Jeor: sex, age, height, weight). Weight =
  latest entry on or before the activity date. Settings changes recompute all activities (1247 → milliseconds).
- `sync` — `SyncRunner` (`tryLock`, states), `SyncJob` (`@Scheduled` tick every 5 min that runs when
  `nextRunAt = lastRun + interval + jitter` is due, so interval/jitter are editable at runtime), `SyncState` in Mongo.
- `notify` — `SlackClient` (`chat.postMessage`, token + channel from secrets), `ProblemNotifier` (one message on start,
  ≤1 reminder/day, one on recovery; category + description + app link; text passed through `Redactor`).
- `web` — JSON API + Polish vanilla-JS SPA: Aktywności (search, type/date filters, sorting), Szczegóły (stats,
  calories with method, Leaflet map), Ustawienia (body parameters, weight history, interval, kill switch), Sesja
  (paste, write-only), Import (server-side file), status bar + banners.
- Import: no upload. The ZIP is placed in `/mnt/data/footprint/import/` on minipc (`/data/import` in the container);
  the Import page lists ZIPs found there and imports the chosen one. The source `/home/michal/export_82817124.zip` on
  minipc is moved there and **deleted after a successful import** (decision 2026-10-16).

### 10.4 Deployment (to confirm before touching shared config)

- `footprint-service` in `~/docker/docker-compose.yml`: `build: ./footprint-build`, `user: "1000:1000"`,
  `/mnt/data/footprint:/data`, secrets `footprint.yml` (Mongo URI) and `slack_token`, port `8093:8080`,
  `TZ=Europe/Warsaw`, `MICRONAUT_ENVIRONMENTS=minipc`.
- `routes.inc`: `location = /footprint { return 301 /footprint/; }` and `location /footprint/ { proxy_pass
  http://footprint-service:8080/; }` — same as dziennik; no body-size change needed since the export is not uploaded.
- Welcome page: a new `<h2>Sport</h2>` section with a Footprint card.
