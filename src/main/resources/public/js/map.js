import {el, replaceChildren} from './dom.js';
import {formatDuration, routeSegments} from './format.js';

const TILES = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ATTRIBUTION = '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>';
const MAX_ZOOM = 19;
const VISIBLE_STYLE = {color: '#0e9f6e', weight: 4, opacity: 0.9};
const HIDDEN_STYLE = {color: '#7c8597', weight: 4, opacity: 0.8, dashArray: '6 8'};
const PAUSE_STYLE = {color: '#7c8597', weight: 2, opacity: 0.7, dashArray: '2 6'};
const START_STYLE = {radius: 6, color: '#ffffff', weight: 2, fillColor: '#16a34a', fillOpacity: 1};
const END_STYLE = {radius: 6, color: '#ffffff', weight: 2, fillColor: '#dc2626', fillOpacity: 1};
const STOP_STYLE = {radius: 5, color: '#ffffff', weight: 2, fillColor: '#d97706', fillOpacity: 1};
const FIT_PADDING = [24, 24];

/**
 * Draws the route with Leaflet; hidden parts (privacy) are dashed grey, jumps across a pause thin dotted grey, stops are
 * amber dots. Gives the map, or null without Leaflet.
 */
export function drawRoute(container, route, stops = []) {
    if (!window.L) {
        replaceChildren(container, el('p', {class: 'empty'}, 'Nie udało się wczytać biblioteki mapy (Leaflet).'));
        return null;
    }
    const map = L.map(container, {scrollWheelZoom: false});
    L.tileLayer(TILES, {maxZoom: MAX_ZOOM, attribution: ATTRIBUTION}).addTo(map);
    const lines = routeSegments(route).map(segment => L.polyline(segment.points, style(segment)).addTo(map));
    const first = [route.latitude[0], route.longitude[0]];
    const last = [route.latitude.at(-1), route.longitude.at(-1)];
    stops.forEach(stop => L.circleMarker([stop.latitude, stop.longitude], STOP_STYLE)
        .bindTooltip(`Postój ${formatDuration(stop.seconds)}`).addTo(map));
    L.circleMarker(first, START_STYLE).bindTooltip('Start').addTo(map);
    L.circleMarker(last, END_STYLE).bindTooltip('Meta').addTo(map);
    map.fitBounds(L.featureGroup(lines).getBounds(), {padding: FIT_PADDING});
    return map;
}

function style(segment) {
    if (segment.pause) {
        return PAUSE_STYLE;
    }
    return segment.hidden ? HIDDEN_STYLE : VISIBLE_STYLE;
}
