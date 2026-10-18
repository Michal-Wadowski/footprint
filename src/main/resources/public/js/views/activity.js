import {fetchActivity, fetchRoute} from '../api.js';
import {details, el, errorBox, replaceChildren} from '../dom.js';
import {formatDistance, formatDuration, formatInteger, formatKcal, formatLocalDateTime, formatSpeed, methodLabel, sportLabel,
    routeSegments, splitUnit} from '../format.js';
import {icon} from '../icons.js';
import {sportBadge} from './activities.js';
import {drawRoute} from '../map.js';

let openedMap = null;
let openedId = null;

/** Full page, for a link opened directly (#activity/123). */
export async function render(container, {argument}) {
    replaceChildren(container, el('p', {class: 'empty'}, 'Wczytywanie…'));
    try {
        const [activity, route] = await load(argument);
        const map = el('div', {class: 'map'});
        replaceChildren(container,
            el('p', {}, el('a', {href: '#activities', class: 'back', onclick: event => {
                if (history.length > 1) {
                    event.preventDefault();
                    history.back();
                }
            }}, icon('back'), 'Lista aktywności')),
            el('article', {class: 'card activity'}, card(activity, route, map)));
        if (route?.latitude?.length) {
            drawRoute(map, route, stops(activity));
        }
    } catch (error) {
        replaceChildren(container, errorBox(error));
    }
}

/** Opens the activity over the list, so the list keeps its scroll position and filters. */
export async function openDialog(id) {
    const dialog = document.getElementById('activity-dialog');
    const body = document.getElementById('activity-dialog-body');
    closeMap();
    openedId = id;
    replaceChildren(body, el('p', {class: 'empty'}, 'Wczytywanie…'));
    if (!dialog.open) {
        dialog.showModal();
    }
    try {
        const [activity, route] = await load(id);
        // A slow answer for an activity that was closed or replaced in the meantime is dropped
        if (openedId !== id || !dialog.open) {
            return;
        }
        const map = el('div', {class: 'map'});
        replaceChildren(body, el('article', {class: 'activity'}, card(activity, route, map)));
        if (route?.latitude?.length) {
            openedMap = drawRoute(map, route, stops(activity));
        }
    } catch (error) {
        if (openedId === id) {
            replaceChildren(body, errorBox(error));
        }
    }
}

export function setUpDialog() {
    const dialog = document.getElementById('activity-dialog');
    dialog.addEventListener('close', () => {
        openedId = null;
        closeMap();
        replaceChildren(document.getElementById('activity-dialog-body'));
    });
    // A click on the dimmed area around the window closes it, as in dziennik
    dialog.addEventListener('click', event => {
        if (event.target === dialog) {
            dialog.close();
        }
    });
    // A link inside the window (e.g. to the settings) goes to another page, which the window would cover
    window.addEventListener('hashchange', () => dialog.open && dialog.close());
}

function closeMap() {
    openedMap?.remove();
    openedMap = null;
}

function load(id) {
    return Promise.all([fetchActivity(id), fetchRoute(id)]);
}

function card(activity, route, map) {
    return [
        el('div', {class: 'activity-head'}, sportBadge(activity.sportType, 'large'),
            el('div', {},
                el('h2', {}, activity.name || '(bez nazwy)'),
                el('p', {class: 'meta'}, `${formatLocalDateTime(activity.localStart)} · ${sportLabel(activity.sportType)}`))),
        activity.description ? el('p', {class: 'description'}, activity.description) : null,
        stats(activity),
        calories(activity.calories),
        route?.latitude?.length ? [map, legend(route, stops(activity))] : el('p', {class: 'empty'}, 'Ta aktywność nie ma trasy GPS.'),
        details([
            ['Poprawka GPS', gpsCorrection(activity.gpsCorrection)],
            ['Źródło', activity.source === 'EXPORT' ? 'eksport danych Stravy' : 'strava.com (synchronizacja)'],
            ['Na Stravie', el('a', {href: activity.stravaUrl, target: '_blank', rel: 'noopener noreferrer', class: 'external'},
                activity.stravaUrl, icon('external'))],
        ]),
    ];
}

function stats(activity) {
    const tiles = [
        ['route', 'Dystans', formatDistance(activity.distanceMeters)],
        ['timer', 'Czas ruchu', formatDuration(activity.movingSeconds)],
        ['clock', 'Czas całkowity', formatDuration(activity.elapsedSeconds)],
        ['stop', 'Czas postojów', stoppedSeconds(activity) > 0 ? formatDuration(stoppedSeconds(activity)) : null],
        ['gauge', activity.sportType === 'Ride' || activity.sportType === 'Canoeing' ? 'Prędkość' : 'Tempo',
            formatSpeed(activity.sportType, activity.movingSpeed)],
        ['mountain', 'Przewyższenie', activity.elevationGainMeters != null ? `${formatInteger(activity.elevationGainMeters)} m` : null],
        ['heart', 'Śr. tętno', activity.averageHeartRate != null ? `${activity.averageHeartRate} bpm` : null],
        ['heart', 'Maks. tętno', activity.maxHeartRate != null ? `${activity.maxHeartRate} bpm` : null],
    ].filter(([, , value]) => value);
    return el('div', {class: 'stats'}, tiles.map(([iconName, label, value]) => {
        const [number, unit] = splitUnit(value);
        return el('div', {class: `stat stat-${iconName}`},
            el('span', {class: 'stat-label'}, icon(iconName), label),
            el('span', {class: 'stat-value'}, number, unit ? el('small', {}, ` ${unit}`) : null));
    }));
}

function calories(value) {
    return el('div', {class: 'calories'},
        el('div', {class: 'calories-head'}, icon('flame', 'calories-icon'),
            el('div', {}, el('span', {class: 'stat-label'}, 'Kalorie ponad spoczynek (obliczone w aplikacji)'),
                el('span', {class: 'stat-value'}, ...splitKcal(formatKcal(value))))),
        el('div', {class: 'method'}, el('strong', {}, `Metoda: ${methodLabel(value?.method)}`), el('br'), value?.explanation ?? ''),
        value?.method === 'NONE' ? el('a', {href: '#settings'}, 'Uzupełnij dane w ustawieniach') : null);
}

function splitKcal(text) {
    const [number, unit] = splitUnit(text);
    return [number, unit ? el('small', {}, ` ${unit}`) : null];
}

function gpsCorrection(correction) {
    if (!correction) {
        return null;
    }
    const removed = correction.removedPoints > 0
        ? `usunięto ${formatInteger(correction.removedPoints)} błędnych punktów (skoki, dryf, jazda pojazdem), ` : '';
    const stopCount = correction.stops?.length ? `, ${formatInteger(correction.stops.length)} postojów na mapie` : '';
    return `${removed}postoje bez ruchu${stopCount}, trasa wyprostowana; zapis Stravy: ${formatDistance(correction.recordedMeters)}, `
        + `czas ruchu ${formatDuration(correction.recordedMovingSeconds)}`;
}

function stops(activity) {
    return activity.gpsCorrection?.stops ?? [];
}

/** Standing, crawling and recording gaps: everything that is not moving time. */
function stoppedSeconds(activity) {
    return Math.max(0, activity.elapsedSeconds - activity.movingSeconds);
}

function legend(route, stops) {
    return el('p', {class: 'legend'},
        el('span', {class: 'swatch visible'}), ' trasa',
        route.hidden?.some(Boolean) ? [' ', el('span', {class: 'swatch hidden'}), ' część ukryta przed innymi (start/koniec, strefy prywatności)'] : null,
        routeSegments(route).some(segment => segment.pause) ? [' ', el('span', {class: 'swatch pause'}), ' przerwa w zapisie (5 min lub dłużej)'] : null,
        stops.length ? [' ', el('span', {class: 'swatch stop'}), ' postój (1 min lub dłużej)'] : null);
}
