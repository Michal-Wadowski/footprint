import {fetchActivities, fetchTypes} from '../api.js';
import {navigate, replaceParameters} from '../app.js';
import {openDialog} from './activity.js';
import {dateInput, el, empty, errorBox, replaceChildren} from '../dom.js';
import {formatDistance, formatDuration, formatKcal, formatLocalDateTime, formatSpeed, formatTotalDuration, pageRanges, splitUnit,
    sportIcon, sportLabel} from '../format.js';
import {icon} from '../icons.js';

const PAGE_SIZE = 50;
const SEARCH_DELAY_MS = 250;
const SORTS = [
    ['DATE_DESC', 'Najnowsze'], ['DATE_ASC', 'Najstarsze'], ['DISTANCE_DESC', 'Najdłuższe'], ['DISTANCE_ASC', 'Najkrótsze'],
    ['DURATION_DESC', 'Najdłuższy czas'], ['DURATION_ASC', 'Najkrótszy czas'], ['CALORIES_DESC', 'Najwięcej kcal'],
    ['CALORIES_ASC', 'Najmniej kcal'], ['NAME_ASC', 'Nazwa A–Z'],
];

let searchTimer = null;

export async function render(container, {parameters}) {
    const filters = {
        q: parameters.get('q') ?? '',
        types: (parameters.get('type') ?? '').split(',').filter(Boolean),
        from: parameters.get('from') ?? '',
        to: parameters.get('to') ?? '',
        sort: parameters.get('sort') ?? 'DATE_DESC',
        page: Math.max(1, Number(parameters.get('page')) || 1),
    };
    const list = el('div', {class: 'activity-list'});
    const summary = el('div', {class: 'summary'});
    const pagerTop = el('nav', {class: 'pager', 'aria-label': 'Strony wyników'});
    const pagerBottom = el('nav', {class: 'pager', 'aria-label': 'Strony wyników'});
    const typeChips = el('div', {class: 'chips', 'aria-label': 'Rodzaj aktywności'});
    const search = el('input', {type: 'search', class: 'search', placeholder: 'Szukaj w nazwie i opisie…', value: filters.q,
        'aria-label': 'Szukaj', oninput: event => {
            filters.q = event.target.value;
            clearTimeout(searchTimer);
            searchTimer = setTimeout(reload, SEARCH_DELAY_MS);
        }});
    const from = dateInput(filters.from, {label: 'Od dnia', onchange: value => {
        filters.from = value;
        reload();
    }});
    const to = dateInput(filters.to, {label: 'Do dnia', onchange: value => {
        filters.to = value;
        reload();
    }});
    const sort = el('select', {'aria-label': 'Sortowanie', onchange: event => {
        filters.sort = event.target.value;
        reload();
    }}, SORTS.map(([value, label]) => el('option', {value, selected: value === filters.sort}, label)));
    const clear = el('button', {type: 'button', class: 'secondary', onclick: () => navigate('activities')}, 'Wyczyść');

    replaceChildren(container,
        el('section', {class: 'toolbar-card'},
            el('div', {class: 'filters'}, search, el('label', {}, 'od ', from), el('label', {}, 'do ', to), sort, clear),
            typeChips),
        summary, pagerTop, list, pagerBottom);

    fetchTypes().then(types => renderChips(typeChips, types, filters, reload)).catch(() => {});
    await load();

    // A changed filter starts again at the first range
    async function reload() {
        filters.page = 1;
        await load();
    }

    async function showPage(page) {
        filters.page = page;
        await load();
        summary.scrollIntoView({block: 'nearest'});
    }

    async function load() {
        replaceParameters(toParameters(filters));
        const query = toParameters(filters);
        query.delete('page');
        query.set('offset', (filters.page - 1) * PAGE_SIZE);
        query.set('limit', PAGE_SIZE);
        if (filters.types.length) {
            query.delete('type');
            filters.types.forEach(type => query.append('type', type));
        }
        try {
            const result = await fetchActivities(query);
            const items = result.activities ?? [];
            replaceChildren(list, items.length ? items.map(row) : empty('Brak aktywności dla tych filtrów'));
            const totals = result.totals;
            replaceChildren(summary,
                total('list', 'aktywności', String(totals.count)),
                total('route', 'dystans', formatDistance(totals.distanceMeters)),
                total('timer', 'w ruchu', formatTotalDuration(totals.movingSeconds)),
                total('flame', 'kalorie', formatKcal({kcal: totals.kcal})));
            [pagerTop, pagerBottom].forEach(pager => renderPager(pager, totals.count, filters.page, showPage));
        } catch (error) {
            replaceChildren(list, errorBox(error));
        }
    }
}

function total(iconName, label, value) {
    return el('div', {class: `total total-${iconName}`}, icon(iconName),
        el('span', {}, el('span', {class: 'total-value'}, value), el('span', {class: 'total-label'}, label)));
}

function renderPager(container, total, current, showPage) {
    const ranges = pageRanges(total, PAGE_SIZE, current);
    replaceChildren(container, ranges.length > 1 ? ranges.map(range => range === null
        ? el('span', {class: 'gap', 'aria-hidden': 'true'}, '…')
        : el('button', {
            type: 'button',
            class: range.page === current ? 'range active' : 'range',
            'aria-current': range.page === current ? 'page' : null,
            onclick: () => showPage(range.page),
        }, `${range.from}–${range.to}`)) : null);
}

function renderChips(container, types, filters, reload) {
    replaceChildren(container, types.map(type => el('button', {
        type: 'button',
        class: filters.types.includes(type) ? 'chip active' : 'chip',
        'aria-pressed': filters.types.includes(type) ? 'true' : 'false',
        onclick: () => {
            filters.types = filters.types.includes(type) ? filters.types.filter(other => other !== type) : [...filters.types, type];
            renderChips(container, types, filters, reload);
            reload();
        },
    }, icon(sportIcon(type), `sport-${sportIcon(type)}`), sportLabel(type))));
}

function toParameters(filters) {
    const parameters = new URLSearchParams();
    if (filters.q) {
        parameters.set('q', filters.q);
    }
    if (filters.types.length) {
        parameters.set('type', filters.types.join(','));
    }
    if (filters.from) {
        parameters.set('from', filters.from);
    }
    if (filters.to) {
        parameters.set('to', filters.to);
    }
    if (filters.sort !== 'DATE_DESC') {
        parameters.set('sort', filters.sort);
    }
    if (filters.page > 1) {
        parameters.set('page', filters.page);
    }
    return parameters;
}

function row(activity) {
    // The link still works for a new tab; a plain click opens the window instead of leaving the list
    return el('a', {class: 'activity-row', href: `#activity/${activity.id}`, onclick: event => {
        if (event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
            event.preventDefault();
            openDialog(activity.id);
        }
    }},
        sportBadge(activity.sportType),
        el('span', {class: 'main'},
            el('span', {class: 'name'}, activity.name || '(bez nazwy)'),
            el('span', {class: 'meta'}, `${formatLocalDateTime(activity.localStart)} · ${sportLabel(activity.sportType)}`
                + (activity.hasRoute ? '' : ' · bez GPS'))),
        el('span', {class: 'figures'},
            figure(formatDistance(activity.distanceMeters)),
            figure(formatDuration(activity.movingSeconds)),
            figure(formatSpeed(activity.sportType, activity.movingSpeed)),
            el('span', {class: 'kcal', title: activity.calories?.explanation ?? ''}, icon('flame'), formatKcal(activity.calories))));
}

/** The sport's icon on a disc in its colour. */
export function sportBadge(type, className = '') {
    return el('span', {class: `sport sport-${sportIcon(type)} ${className}`.trim(), title: sportLabel(type)}, icon(sportIcon(type)));
}

function figure(text) {
    const [value, unit] = splitUnit(text);
    return el('span', {}, value, unit ? el('small', {}, ` ${unit}`) : null);
}
