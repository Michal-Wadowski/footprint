import {fetchStatus} from './api.js';
import {el, replaceChildren} from './dom.js';
import {formatInstant} from './format.js';
import {icon} from './icons.js';
import * as activities from './views/activities.js';
import * as activity from './views/activity.js';
import * as importView from './views/import.js';
import * as session from './views/session.js';
import * as settings from './views/settings.js';
import * as status from './views/status.js';

const STATUS_REFRESH_MS = 15 * 1000;
const STATUS_REFRESH_WHILE_RUNNING_MS = 3 * 1000;

/** Views by hash route ("#activity/123" → activity with "123"). */
const VIEWS = {
    activities: {view: activities, label: 'Aktywności', icon: 'list'},
    activity: {view: activity},
    status: {view: status, label: 'Status', icon: 'pulse'},
    session: {view: session, label: 'Sesja', icon: 'key'},
    settings: {view: settings, label: 'Ustawienia', icon: 'sliders'},
    import: {view: importView, label: 'Import', icon: 'package'},
};
const DEFAULT_ROUTE = 'activities';

let lastStatus = null;
let statusTimer = null;

function route() {
    const hash = location.hash.slice(1);
    const [path, query = ''] = hash.split('?');
    const [name, argument] = path.split('/');
    return {name: VIEWS[name] ? name : DEFAULT_ROUTE, argument, parameters: new URLSearchParams(query)};
}

export function navigate(name, argument, parameters) {
    const query = parameters?.toString();
    location.hash = [name, argument].filter(Boolean).join('/') + (query ? `?${query}` : '');
}

/** Replaces only the query of the current view (filters), without adding a history entry per keystroke. */
export function replaceParameters(parameters) {
    const {name, argument} = route();
    const query = parameters.toString();
    history.replaceState(null, '', `#${[name, argument].filter(Boolean).join('/')}${query ? `?${query}` : ''}`);
}

function renderTabs(current) {
    const active = current === 'activity' ? 'activities' : current;
    replaceChildren(document.getElementById('tabs'), Object.entries(VIEWS)
        .filter(([, entry]) => entry.label)
        .map(([name, entry]) => el('button', {
            type: 'button',
            class: name === active ? 'active' : '',
            'aria-current': name === active ? 'page' : null,
            onclick: () => navigate(name),
        }, icon(entry.icon), entry.label)));
}

async function render() {
    const current = route();
    renderTabs(current.name);
    const content = document.getElementById('content');
    await VIEWS[current.name].view.render(content, {argument: current.argument, parameters: current.parameters, status: lastStatus,
        refreshStatus});
}

function renderBanners(statusView) {
    const sync = statusView.sync;
    const state = sync.state;
    const banners = [];
    if (sync.killSwitch) {
        banners.push(banner('warn', 'power', 'Wyłącznik awaryjny jest włączony — nic nie jest wysyłane do Stravy.', 'Ustawienia', 'settings'));
    }
    if (state.block) {
        banners.push(banner('danger', 'stop', `Synchronizacja wstrzymana: ${state.block.reason}. Wymaga potwierdzenia.`, 'Status', 'status'));
    }
    if (!sync.session) {
        banners.push(banner('info', 'key', 'Brak sesji Strava — synchronizacja nie działa, przeglądanie tak.', 'Wklej sesję', 'session'));
    } else if (state.sessionExpired) {
        banners.push(banner('danger', 'key', 'Sesja Strava wygasła — synchronizacja wstrzymana.', 'Wklej nową sesję', 'session'));
    }
    replaceChildren(document.getElementById('banners'), banners);
}

function banner(kind, iconName, text, linkText, target) {
    return el('div', {class: `banner banner-${kind}`}, icon(iconName), el('span', {}, text),
        el('a', {href: `#${target}`}, linkText));
}

function renderStatusBar(statusView) {
    const sync = statusView.sync;
    const state = sync.state;
    const parts = [
        sync.running ? '🔄 Synchronizacja trwa…' : `Ostatnia udana synchronizacja: ${formatInstant(state.lastSuccessAt)}`,
        state.nextRunAt && !sync.running ? `następna: ${formatInstant(state.nextRunAt)}` : null,
        state.lastError ? `ostatni błąd: ${state.lastError.category} (${formatInstant(state.lastError.at)})` : null,
    ].filter(Boolean);
    replaceChildren(document.getElementById('status'), parts.join(' · '));
}

export async function refreshStatus() {
    clearTimeout(statusTimer);
    try {
        lastStatus = await fetchStatus();
        renderBanners(lastStatus);
        renderStatusBar(lastStatus);
    } catch (error) {
        replaceChildren(document.getElementById('status'), `Brak połączenia z aplikacją: ${error.message}`);
    }
    statusTimer = setTimeout(refreshStatus, lastStatus?.sync?.running ? STATUS_REFRESH_WHILE_RUNNING_MS : STATUS_REFRESH_MS);
    return lastStatus;
}

activity.setUpDialog();
window.addEventListener('hashchange', render);
refreshStatus().then(render);
