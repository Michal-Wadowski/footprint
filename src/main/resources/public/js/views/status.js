import {fetchStatus, startSync, unblockSync} from '../api.js';
import {details, el, empty, errorBox, replaceChildren} from '../dom.js';
import {formatInstant} from '../format.js';
import {icon} from '../icons.js';

const POLL_MS = 3000;
const CATEGORY_LABELS = {
    SESSION_EXPIRED: 'sesja wygasła',
    CHALLENGED: 'możliwa blokada / weryfikacja',
    RATE_LIMITED: 'ograniczenie liczby zapytań',
    SCHEMA_CHANGED: 'zmiana formatu odpowiedzi',
    NETWORK: 'błąd sieci',
    UNEXPECTED: 'nieoczekiwany błąd',
};

let pollTimer = null;

export async function render(container, {refreshStatus}) {
    clearTimeout(pollTimer);
    let view;
    try {
        view = await fetchStatus();
    } catch (error) {
        replaceChildren(container, errorBox(error));
        return;
    }
    const sync = view.sync;
    const state = sync.state;
    const message = el('p', {class: 'message'});
    const rerender = async () => {
        await refreshStatus();
        await render(container, {refreshStatus});
    };
    const syncButton = el('button', {type: 'button', disabled: Boolean(sync.running), onclick: async () => {
        try {
            const outcome = await startSync();
            replaceChildren(message, outcome.started ? 'Synchronizacja uruchomiona.' : `Nie uruchomiono: ${outcome.reason}`);
            await rerender();
        } catch (error) {
            replaceChildren(message, errorBox(error));
        }
    }}, sync.running ? 'Synchronizacja trwa…' : 'Synchronizuj teraz');

    replaceChildren(container,
        el('section', {class: 'card'},
            el('h2', {}, 'Synchronizacja'),
            details([
                ['Stan', sync.running ? `trwa (od ${formatInstant(sync.running.since)}, ${sync.running.trigger === 'MANUAL' ? 'ręczna' : 'planowa'})`
                    : (state.block ? 'wstrzymana do potwierdzenia' : state.sessionExpired ? 'wstrzymana — sesja wygasła'
                        : sync.killSwitch ? 'wyłączona (wyłącznik awaryjny)' : 'gotowa')],
                ['Ostatnia udana', formatInstant(state.lastSuccessAt)],
                ['Wynik', state.lastResult ? `nowe: ${state.lastResult.added}, zmienione: ${state.lastResult.updated}, `
                    + `oczekujące: ${state.lastResult.pending}, zapytań: ${state.lastResult.requests}` : null],
                ['Ostatni błąd', state.lastError ? `${CATEGORY_LABELS[state.lastError.category] ?? state.lastError.category} `
                    + `(${formatInstant(state.lastError.at)}): ${state.lastError.message}` : 'brak'],
                ['Następna planowa', formatInstant(state.nextRunAt)],
            ]),
            el('div', {class: 'actions'}, syncButton), message),
        state.block ? el('section', {class: 'card danger'},
            el('h2', {}, icon('stop'), 'Wstrzymano po możliwej blokadzie'),
            el('p', {}, `Powód: ${state.block.reason} (od ${formatInstant(state.block.since)}).`),
            el('p', {}, 'Zanim wznowisz: zaloguj się na strava.com w przeglądarce i sprawdź, czy konto działa normalnie '
                + '(brak captchy, ostrzeżeń, wylogowania). Jeśli coś jest nie tak, nie wznawiaj.'),
            el('button', {type: 'button', class: 'danger', onclick: async () => {
                if (confirm('Potwierdzasz, że konto Strava działa normalnie i synchronizacja może zostać wznowiona?')) {
                    await unblockSync();
                    await rerender();
                }
            }}, 'Potwierdzam, wznów synchronizację')) : null,
        el('section', {class: 'card'},
            el('h2', {}, 'Sesja Strava'),
            sync.session ? details([
                ['Wklejona', formatInstant(sync.session.pastedAt)],
                ['Ostatnio zaakceptowana przez Stravę', formatInstant(sync.session.lastAcceptedAt)],
                ['Ciasteczka (same nazwy)', (sync.session.cookieNames ?? []).join(', ')],
            ]) : empty('Brak sesji.'),
            el('p', {}, el('a', {href: '#session'}, 'Wklej nową sesję'))),
        el('section', {class: 'card'},
            el('h2', {}, 'Odrzucone lub nieczytelne odpowiedzi (30 dni)'),
            (view.failedResponses ?? []).length
                ? el('div', {class: 'table-scroll'}, el('table', {class: 'table'},
                    el('thead', {}, el('tr', {}, ['Kiedy', 'Zapytanie', 'Powód', 'Status', ''].map(text => el('th', {}, text)))),
                    el('tbody', {}, view.failedResponses.map(response => el('tr', {},
                        el('td', {}, formatInstant(response.at)), el('td', {}, response.name), el('td', {}, response.reason),
                        el('td', {}, response.status),
                        el('td', {}, el('a', {href: `api/status/failed-responses/${response.id}`, target: '_blank'},
                            `treść (${response.bodyChars} zn.)`)))))))
                : empty('Brak.')));
    if (sync.running) {
        pollTimer = setTimeout(() => {
            if (location.hash.startsWith('#status')) {
                rerender();
            }
        }, POLL_MS);
    }
}
