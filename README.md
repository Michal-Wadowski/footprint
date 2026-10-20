# Footprint

A mirror of my own Strava activities on minipc. It reads them with my own browser session (I don't have a Strava
subscription, so the official API is not an option), computes calories itself, and lets me browse, search and map
everything, also when Strava is unreachable.

- History comes once from the official export ("Download your data" ZIP).
- New activities come from a small, polite sync every few hours.
- How Strava's web UI works, with evidence from real responses: [`docs/research.md`](docs/research.md).

## ⚠️ Risk: read this first

Reading strava.com with a session instead of the official API **violates Strava's terms of service**. Strava has
named scraping as a reason for tightening its developer program in 2026, so detection may get stricter. The
realistic worst case is a **suspended or banned Strava account**. I accept this for my own account. The app keeps
the risk low:

- **Small footprint.** A run makes the same requests as a person checking for new activities: the "My Activities"
  page, its first list page, then each new activity's page and its two streams calls. Requests go one at a time,
  3–8 s apart, at most 20 per run and at most 5 new activities per run. A run with one new activity makes 5
  requests. Runs happen every 6 h ± 30 min.
- **No bulk refetching.** History comes from the export.
- **No evasion.** No automated login, captcha solving, IP rotation or fingerprint spoofing. Requests carry the
  User-Agent of the browser the session was copied from.
- **Stops at the first sign of trouble.** A 403, an unexpected redirect, a page where data was expected, a second
  429, or a page logged in as someone else all **block every request** until I confirm in the app (Status → "Potwierdzam,
  wznów synchronizację"). Check strava.com in the browser first.
- **Kill switch** (Settings → "Włącz wyłącznik awaryjny"). The HTTP layer checks it before **every** request, so it
  also stops a run in progress. Nothing at all goes to Strava while it is on.
- **Works without Strava.** Browsing, search, maps and calories use stored data only.

## Using the app

minipc: <http://192.168.0.52/footprint/> on the LAN, the public HTTPS address (`/footprint/`) from outside (with password).

| Page | What it does |
|---|---|
| Aktywności | Search name and description (case and Polish diacritics ignored), filter by type and date, sort, totals. Click an activity for stats, calories with the method used, and the route on an OpenStreetMap map. |
| Status | Session and sync state, "Synchronizuj teraz", unblock after a challenge, rejected responses kept for 30 days. |
| Sesja | Paste a new session. |
| Ustawienia | Body data and weight history for calories, sync interval and jitter, kill switch. |
| Import | Import an export ZIP from the server, and reparse stored data. |

Banners on every page show an expired session, a block or the kill switch.

### Renewing the session

The session is just my browser's cookies. When it expires (Slack says "sesja Strava wygasła", the app shows a banner,
scheduled sync pauses):

1. Log in to strava.com in the browser by hand.
2. Open DevTools → Network (F12), go to "My Activities" (`strava.com/athlete/training`).
3. Right-click the `training_activities` (or `training`) request → Copy → **Copy as cURL (POSIX)**.
   "Copy Request Headers" also works.
4. Paste it on the **Sesja** page and save.

The app keeps the cookies, User-Agent and Accept-Language from the paste in `/data/session.json` (mode 600, not in the
database). It never shows the values back, never logs them, and redacts them from errors, kept responses and
notifications. If Strava sets new cookies on an accepted response, they are saved. Cookies from a rejected
response (a logged-out answer sets a fresh anonymous session) are not saved.

### Importing the export

1. Request the archive on strava.com: Settings → My Account → "Download or Delete Your Account" → "Request your archive".
2. Copy the ZIP to `/mnt/data/footprint/import/` on minipc.
3. On the **Import** page, pick the file and press "Importuj". Keep "usuń plik ZIP po udanym imporcie" checked to delete
   the ZIP afterwards; the raw CSV row and GPX of each activity stay in the database.

What to expect:

- The whole file is validated first: CSV header, every row, every GPX. On any problem nothing is written and the page
  lists what didn't match.
- Importing twice changes nothing. Activities already synced from strava.com are not overwritten.
- Only a **Polish-language** export is understood (the CSV headers and dates are localised, see research §8).
  Activity types are mapped in `ExportCsvParser.SPORT_TYPES`; an unknown type stops the import and names the type to
  add.
- Track files: `.gpx` and `.gpx.gz` are supported. My export only has GPX; FIT/TCX are refused with a clear message.

### Calories

Computed by the app, never taken from Strava, and always **net**: the energy burned **above resting**, i.e. the extra
compared with doing nothing for the same time. Formulas and the MET table live in one place:
[`CalorieFormulas.java`](src/main/java/ddns/wadosm/footprint/calories/CalorieFormulas.java).

- **Resting rate** comes from Mifflin-St Jeor (sex, age, height, weight) / 24 per hour. Without sex, birth date or
  height it is 1 kcal per kg per hour.
- **With heart rate**, the Keytel et al. (2005) formula gives the total energy over the moving time; the resting
  energy for that time is subtracted. Needs sex and birth date.
- **Without heart rate**, (MET − 1) × resting rate × hours, with MET by sport type and average moving speed
  (Compendium of Physical Activities). Resting is 1 MET by definition, so (MET − 1) is the part above rest.
- **Age** is computed from the birth date for the day of each activity.
- **Weight** is the latest entry on or before the activity's date. Activities older than the first entry use the
  first one, and the explanation says so.
- **Every activity shows** the method and all inputs. Saving body data or weights recomputes all activities, and so
  does every start of the app (a deploy with changed formulas applies at once).

To tweak:

- Edit the MET bands in `MET_BY_SPEED`.
- `SAME_MET_AS` maps related sport types to the same bands.
- A type missing from both uses `DEFAULT_MET`.
- Change the coefficients in the same class.

Then `./deploy/deploy-minipc.sh`; calories are recomputed when the app starts.

## GPS errors and smoothing

Recorded routes have jumps, slow drifts, stretches recorded in a vehicle after the activity had ended, zigzag noise,
and GPS wander while standing (a phone left indoors "walks" around for an hour). Every route is corrected: in the sync,
in the export import, and on "Parsuj ponownie" (Import page) for everything already stored. The raw streams and GPX
stay untouched in the database. The steps are in
[`src/main/java/ddns/wadosm/footprint/activity`](src/main/java/ddns/wadosm/footprint/activity):

1. **`GpsFilter`** drops impossible points. It keeps the largest set of points in which each one is reachable from the
   previous kept one at a maximum speed plus 5 m: twice the activity's own average moving speed, within the sport's
   bounds (Walk/Hike 3.5–4 m/s, Run 4.5–8, Ride 10–25, Canoeing 3–6, other types 5–15). A point no recent point can
   reach may start a new piece of the route at a cost of 30 points, so a long genuine relocation survives but a short
   excursion that has to jump back is dropped. After a 5-minute pause any position is allowed. A second pass catches
   a phone that "runs on" while you wait (at a crossing) and then snaps back: a link longer than 20 m and faster than
   twice your pace is the snap, and everything since the point nearest to where it lands (up to 60 s back) goes, if
   it strayed more than 20 m.
2. **`GpsNoise`** estimates the GPS noise at each point from how far it lies from the line between its neighbours
   (rolling median, at least 3 m).
3. **`StandingDetector`** marks where the athlete stood. A two-state hidden Markov model over the net speed around each
   point (mean position 8 s after minus 8 s before) is decoded with Viterbi; switching state costs, so flickers are
   ignored. "Moving" expects the activity's own average speed. Positions confined to a 25 m radius of gyration for
   ±150 s also count as standing, which catches indoor wander that hops like walking. Each stand collapses to its
   median point: no distance.
4. **`ConstantVelocityFit`** replaces each moving stretch with straight legs at constant speed: optimal change-point
   detection (PELT), weighted least squares with the noise of step 2, a penalty of 20 per leg. Legs slower than
   0.3 m/s count as standing. Legs meet at shared points; a leg next to a stand starts or ends at it.
5. The distance and moving time are measured on the result, without pause gaps. They never exceed Strava's own
   values. Speed and calories follow them.

The activity window shows what was removed and Strava's recorded distance and moving time.

## Sync, errors and notifications

- Scheduled every 6 h ± 30 min (Settings). The job checks every 5 minutes whether a run is due. Scheduled and manual
  runs never overlap; a second one is refused, not queued.
- Incremental and idempotent: new activities are fetched, activities whose listed values changed (name, type,
  description, times, distance) are updated from the list alone, everything is upserted by Strava id. List page 2 is
  read only if every activity on page 1 is new.
- Every response is validated against an explicit schema. On a mismatch the run is aborted, **nothing of the run is
  written**, the redacted response is kept (Status page, 30 days), and Slack gets the list of differences.

| Category | Means | Effect |
|---|---|---|
| `SESSION_EXPIRED` | redirect to `/login`, 401, or a logged-out page | sync paused until a new session is pasted |
| `CHALLENGED` | 403, other redirects, HTML instead of JSON, second 429, another athlete | **everything blocked until confirmed** |
| `RATE_LIMITED` | 429 | one retry after `Retry-After` (else 60 s) |
| `SCHEMA_CHANGED` | response does not match the parser | run aborted, response kept |
| `NETWORK` | timeouts, 5xx after 3 tries with backoff | retried next run; Slack after 3 failed runs in a row |
| `UNEXPECTED` | anything else | Slack |

Slack messages go to `#ai` with the `slack-msg` bot token (`/run/secrets/slack_token`):

- one message when a problem starts;
- at most one reminder a day while it lasts;
- one message when sync works again.

Each message has the category, a short description and a link to the Session or Status page. Secrets are redacted.

**Reparse after a parser fix.** Raw sources are kept next to the parsed data: list item, redacted page and both
streams for synced activities; CSV row and GPX for imported ones. Import → "Parsuj ponownie" rebuilds all activities
and routes from them without contacting Strava.

## Development

Java 25, Maven wrapper, Micronaut 5.2, MongoDB, vanilla-JS single page app in `src/main/resources/public`. It is the
same stack and layout as dziennik; see research §1 for what was reused.

```bash
./mvnw test                                  # unit tests (live tests excluded)
node --test "src/test/js/*.test.mjs"         # frontend helpers
```

**Running locally.** Use the "Footprint local" run configuration, or set `MICRONAUT_ENVIRONMENTS=local` and
`MICRONAUT_CONFIG_FILES=.footprint/secrets.yml`. It uses the `footprint_dev` database on minipc's MongoDB, and
scheduled sync is off locally. Local state is in the gitignored `.footprint/`:

- `secrets.yml` (Mongo URI, see `config/secrets.example.yml`);
- `session.json`;
- `import/`;
- the original captures.

**Test fixtures.** `src/test/resources/raw-responses` holds real responses, anonymised: trimmed pages, shifted
coordinates, no tokens (see its README).

**Live test.** `StravaLiveTest` makes 2 real requests with `.footprint/session.json`:

```bash
MICRONAUT_ENVIRONMENTS=local MICRONAUT_CONFIG_FILES=.footprint/secrets.yml ./mvnw test -Dtest=StravaLiveTest -Dtest.excludedGroups=
```

## Deployment

The app runs on minipc as `footprint-service` (Java 25 JRE container, port 8093). nginx routes it at `/footprint/`:
no password on the LAN, password at the public HTTPS address (`/footprint/`).

Redeploy after changes:

```bash
./deploy/deploy-minipc.sh
```

It sends the sources git knows to redmi-node, builds and tests the jar there in a JDK container (the phone's
`~/.m2` caches Maven's downloads), puts it with `deploy/Dockerfile` into `~/docker/footprint-build/` on minipc,
rebuilds only `footprint-service`, reloads nginx and waits for `/health`.

Set up once on minipc:

- `~/docker/docker-compose.yml`: service `footprint-service` with
  - `/mnt/data/footprint:/data` (session file, `import/`);
  - Docker secrets `footprint.yml` (MongoDB URI with host `mongodb-service`) and `slack_token`, files in `~/.secrets/`,
    mode 600.
- `~/docker/nginx.conf.d/routes.inc`: `location /footprint/` proxying to `http://footprint-service:8080/`.
- `~/docker/welcome-build/index.html (deployed from minipc-projects/welcome)`: the Footprint card.
