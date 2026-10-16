import {fetchActivity, fetchRoute} from '../api.js';
import {details, el, errorBox, replaceChildren} from '../dom.js';
import {formatDistance, formatDuration, formatInteger, formatKcal, formatLocalDateTime, formatSpeed, methodLabel, sportIcon,
    sportLabel} from '../format.js';
import {drawRoute} from '../map.js';

export async function render(container, {argument}) {
    replaceChildren(container, el('p', {class: 'empty'}, 'Wczytywanie…'));
    try {
        const [activity, route] = await Promise.all([fetchActivity(argument), fetchRoute(argument)]);
        const map = el('div', {class: 'map', id: 'map'});
        replaceChildren(container,
            el('p', {}, el('a', {href: '#activities', onclick: event => {
                if (history.length > 1) {
                    event.preventDefault();
                    history.back();
                }
            }}, '← Lista aktywności')),
            el('article', {class: 'card activity'},
                el('h2', {}, `${sportIcon(activity.sportType)} ${activity.name || '(bez nazwy)'}`),
                el('p', {class: 'meta'}, `${formatLocalDateTime(activity.localStart)} · ${sportLabel(activity.sportType)}`),
                activity.description ? el('p', {class: 'description'}, activity.description) : null,
                stats(activity),
                calories(activity.calories),
                route?.latitude?.length ? [map, legend(route)] : el('p', {class: 'empty'}, 'Ta aktywność nie ma trasy GPS.'),
                details([
                    ['Źródło', activity.source === 'EXPORT' ? 'eksport danych Stravy' : 'strava.com (synchronizacja)'],
                    ['Na Stravie', el('a', {href: activity.stravaUrl, target: '_blank', rel: 'noopener noreferrer'}, activity.stravaUrl)],
                ])));
        if (route?.latitude?.length) {
            drawRoute(map, route);
        }
    } catch (error) {
        replaceChildren(container, errorBox(error));
    }
}

function stats(activity) {
    const tiles = [
        ['Dystans', formatDistance(activity.distanceMeters)],
        ['Czas ruchu', formatDuration(activity.movingSeconds)],
        ['Czas całkowity', formatDuration(activity.elapsedSeconds)],
        [activity.sportType === 'Ride' || activity.sportType === 'Canoeing' ? 'Prędkość' : 'Tempo',
            formatSpeed(activity.sportType, activity.movingSpeed)],
        ['Przewyższenie', activity.elevationGainMeters != null ? `${formatInteger(activity.elevationGainMeters)} m` : null],
        ['Śr. tętno', activity.averageHeartRate != null ? `${activity.averageHeartRate} bpm` : null],
        ['Maks. tętno', activity.maxHeartRate != null ? `${activity.maxHeartRate} bpm` : null],
    ].filter(([, value]) => value);
    return el('div', {class: 'stats'}, tiles.map(([label, value]) =>
        el('div', {class: 'stat'}, el('span', {class: 'stat-label'}, label), el('span', {class: 'stat-value'}, value))));
}

function calories(value) {
    return el('div', {class: 'calories'},
        el('div', {}, el('span', {class: 'stat-label'}, 'Kalorie ponad spoczynek (obliczone w aplikacji)'),
            el('span', {class: 'stat-value'}, formatKcal(value))),
        el('div', {class: 'method'}, el('strong', {}, `Metoda: ${methodLabel(value?.method)}`), el('br'), value?.explanation ?? ''),
        value?.method === 'NONE' ? el('a', {href: '#settings'}, 'Uzupełnij dane w ustawieniach') : null);
}

function legend(route) {
    return el('p', {class: 'legend'},
        el('span', {class: 'swatch visible'}), ' trasa',
        route.hidden?.some(Boolean) ? [' ', el('span', {class: 'swatch hidden'}), ' część ukryta przed innymi (start/koniec, strefy prywatności)'] : null);
}
