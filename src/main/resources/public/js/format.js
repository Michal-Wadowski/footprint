// Pure formatting and route helpers (no DOM), tested with node --test.

const SPORTS = {
    Walk: {label: 'Spacer', icon: 'walk', pace: true},
    Run: {label: 'Bieg', icon: 'run', pace: true},
    TrailRun: {label: 'Bieg w terenie', icon: 'run', pace: true},
    Hike: {label: 'Wędrówka', icon: 'hike', pace: true},
    Ride: {label: 'Jazda rowerem', icon: 'ride', pace: false},
    Canoeing: {label: 'Kajak', icon: 'water', pace: false},
    Kayaking: {label: 'Kajak', icon: 'water', pace: false},
};
const DEFAULT_SPORT = {icon: 'medal', pace: false};
const METERS_PER_KM = 1000;
const SECONDS_PER_MINUTE = 60;
const SECONDS_PER_HOUR = 3600;
const MS_TO_KMH = 3.6;
// The same as StandingDetector.PAUSE_SECONDS on the server
const PAUSE_SECONDS = 300;
const DATE_TIME = new Intl.DateTimeFormat('pl-PL', {day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'});
const DATE = new Intl.DateTimeFormat('pl-PL', {weekday: 'short', day: 'numeric', month: 'short', year: 'numeric'});
const KM = new Intl.NumberFormat('pl-PL', {minimumFractionDigits: 2, maximumFractionDigits: 2});
const INTEGER = new Intl.NumberFormat('pl-PL', {maximumFractionDigits: 0});
const ONE_DECIMAL = new Intl.NumberFormat('pl-PL', {minimumFractionDigits: 1, maximumFractionDigits: 1});
const METHOD_LABELS = {HEART_RATE: 'z tętna (Keytel)', MET: 'MET', NONE: 'nie obliczono'};

export function sportLabel(type) {
    return (SPORTS[type] ?? {}).label ?? type;
}

/** Name of the sport's icon (icons.js); also names its colour class, "sport-run". */
export function sportIcon(type) {
    return (SPORTS[type] ?? DEFAULT_SPORT).icon;
}

export function formatDistance(meters) {
    return meters >= METERS_PER_KM ? `${KM.format(meters / METERS_PER_KM)} km` : `${INTEGER.format(meters)} m`;
}

/** "5,96 km" → ["5,96", "km"], "9:30 /km" → ["9:30", "/km"], "56:41" → ["56:41", ""]: the unit is drawn smaller. */
export function splitUnit(text) {
    const match = /^(.*?\d)\s+(\D.*)$/.exec(text ?? '');
    return match ? [match[1], match[2]] : [text ?? '', ''];
}

/** 3761 → "1:02:41", 3554 → "59:14" */
export function formatDuration(totalSeconds) {
    const seconds = Math.round(totalSeconds);
    const hours = Math.floor(seconds / SECONDS_PER_HOUR);
    const minutes = Math.floor((seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE);
    const rest = String(seconds % SECONDS_PER_MINUTE).padStart(2, '0');
    return hours > 0 ? `${hours}:${String(minutes).padStart(2, '0')}:${rest}` : `${minutes}:${rest}`;
}

/** Sum of many activities: 5568540 → "1546 h 49 min" */
export function formatTotalDuration(totalSeconds) {
    const hours = Math.floor(totalSeconds / SECONDS_PER_HOUR);
    const minutes = Math.floor((totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE);
    return hours > 0 ? `${INTEGER.format(hours)} h ${minutes} min` : `${minutes} min`;
}

/** Pace for foot sports ("6:02 /km"), speed for the rest ("19,8 km/h"). */
export function formatSpeed(type, metersPerSecond) {
    if (!metersPerSecond) {
        return '—';
    }
    if ((SPORTS[type] ?? DEFAULT_SPORT).pace) {
        return `${formatDuration(METERS_PER_KM / metersPerSecond)} /km`;
    }
    return `${ONE_DECIMAL.format(metersPerSecond * MS_TO_KMH)} km/h`;
}

export function formatKcal(calories) {
    return calories?.kcal != null ? `${INTEGER.format(calories.kcal)} kcal` : '—';
}

export function methodLabel(method) {
    return METHOD_LABELS[method] ?? method ?? '';
}

export function formatInteger(value) {
    return INTEGER.format(value);
}

/** Local wall time "2026-10-16T17:25:20" (no zone) → "16 paź 2026, 17:25" */
export function formatLocalDateTime(local) {
    return DATE_TIME.format(parseLocal(local));
}

export function formatLocalDate(local) {
    return DATE.format(parseLocal(local));
}

/** An instant (ISO with zone or epoch) in this browser's time zone. */
export function formatInstant(instant) {
    return instant ? DATE_TIME.format(new Date(instant)) : '—';
}

function parseLocal(local) {
    const [date, time = '00:00:00'] = local.split('T');
    const [year, month, day] = date.split('-').map(Number);
    const [hour, minute, second] = time.split(':').map(Number);
    return new Date(year, month - 1, day, hour, minute, second ?? 0);
}

/**
 * Splits a route into consecutive visible/hidden parts for drawing. Neighbouring parts share their boundary point so the
 * line has no gaps, except across a pause of 5 minutes or more, which gets its own two-point part marked {@code pause}.
 */
export function routeSegments(route) {
    const latitude = route.latitude ?? [];
    const longitude = route.longitude ?? [];
    const hidden = route.hidden ?? [];
    const time = route.time ?? [];
    const segments = [];
    for (let index = 0; index < latitude.length; index++) {
        const isHidden = Boolean(hidden[index]);
        const point = [latitude[index], longitude[index]];
        if (index > 0 && time[index] - time[index - 1] >= PAUSE_SECONDS) {
            // Where the athlete went during a pause is unknown: a separate thin line, and the route starts anew
            segments.push({hidden: false, pause: true, points: [[latitude[index - 1], longitude[index - 1]], point]});
            segments.push({hidden: isHidden, points: [point]});
            continue;
        }
        const current = segments.at(-1);
        if (current && !current.pause && current.hidden === isHidden) {
            current.points.push(point);
        } else {
            if (current) {
                current.points.push(point);
            }
            segments.push({hidden: isHidden, points: [point]});
        }
    }
    return segments;
}

/** Full years between an ISO birth date and a date. */
export function ageOn(birthIso, date) {
    const [year, month, day] = birthIso.split('-').map(Number);
    const hadBirthday = date.getMonth() + 1 > month || (date.getMonth() + 1 === month && date.getDate() >= day);
    return date.getFullYear() - year - (hadBirthday ? 0 : 1);
}

/** "2026-10-16" → "16.10.2026" */
export function isoToPolishDate(iso) {
    if (!iso) {
        return '';
    }
    const [year, month, day] = iso.split('-');
    return `${day}.${month}.${year}`;
}

/** "16.10.2026" or "1.2.2026" → "2026-10-16"; null when not a real date in that notation. */
export function polishDateToIso(text) {
    const match = /^(\d{1,2})\.(\d{1,2})\.(\d{4})$/.exec(text.trim());
    if (!match) {
        return null;
    }
    const [day, month, year] = match.slice(1).map(Number);
    const date = new Date(year, month - 1, day);
    if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) {
        return null;
    }
    return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

const PAGER_NEIGHBOURS = 2;

/**
 * Page ranges for a pager: the first and last page, the current one with its neighbours, and null where pages are
 * skipped. Pages count from 1; each entry is {page, from, to} in item numbers (1-based, inclusive).
 */
export function pageRanges(total, pageSize, current) {
    const pages = Math.max(1, Math.ceil(total / pageSize));
    const shown = [...new Set([1, pages, ...Array.from({length: 2 * PAGER_NEIGHBOURS + 1}, (_, index) => current - PAGER_NEIGHBOURS + index)])]
        .filter(page => page >= 1 && page <= pages)
        .sort((a, b) => a - b);
    const ranges = [];
    shown.forEach((page, index) => {
        if (index > 0 && page - shown[index - 1] > 1) {
            ranges.push(null);
        }
        ranges.push({page, from: (page - 1) * pageSize + 1, to: Math.min(page * pageSize, total)});
    });
    return ranges;
}
