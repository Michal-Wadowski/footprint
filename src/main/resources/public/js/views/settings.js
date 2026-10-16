import {fetchSettings, saveSettings, setKillSwitch} from '../api.js';
import {dateInput, el, errorBox, replaceChildren} from '../dom.js';
import {ageOn} from '../format.js';

const MINUTES_PER_HOUR = 60;

export async function render(container, {refreshStatus}) {
    let view;
    try {
        view = await fetchSettings();
    } catch (error) {
        replaceChildren(container, errorBox(error));
        return;
    }
    const settings = view.settings;
    const body = settings.body ?? {};
    const weights = [...(settings.weights ?? [])].sort((a, b) => b.date.localeCompare(a.date));
    const message = el('div', {class: 'message'});
    const sex = el('select', {}, [['', '—'], ['MALE', 'mężczyzna'], ['FEMALE', 'kobieta']]
        .map(([value, label]) => el('option', {value, selected: (body.sex ?? '') === value}, label)));
    const age = el('output', {class: 'readonly-field', 'aria-live': 'polite'});
    const showAge = () => replaceChildren(age, birthDate.isoValue()
        ? `${ageOn(birthDate.isoValue(), new Date())} lat` : '— podaj datę urodzenia');
    const birthDate = dateInput(body.birthDate, {label: 'Data urodzenia', onchange: () => showAge()});
    birthDate.addEventListener('input', () => showAge());
    const height = el('input', {type: 'number', min: 100, max: 250, step: 1, value: body.heightCm ?? ''});
    const interval = el('input', {type: 'number', min: 1, max: 168, step: 0.5, value: settings.syncIntervalMinutes / MINUTES_PER_HOUR});
    const jitter = el('input', {type: 'number', min: 0, step: 1, value: settings.syncJitterMinutes});
    const weightRows = el('tbody');
    const renderWeights = () => replaceChildren(weightRows, weights.map((entry, index) => el('tr', {},
        el('td', {}, dateInput(entry.date, {label: 'Od dnia', onchange: value => {
            entry.date = value;
        }})),
        el('td', {}, el('input', {type: 'number', min: 30, max: 300, step: 0.1, value: entry.kg, onchange: event => {
            entry.kg = Number(event.target.value);
        }})),
        el('td', {}, el('button', {type: 'button', class: 'secondary', onclick: () => {
            weights.splice(index, 1);
            renderWeights();
        }}, 'Usuń')))));
    renderWeights();
    showAge();

    const save = async () => {
        if (birthDate.isoValue() === null || container.querySelector('.date-input.invalid')) {
            replaceChildren(message, el('p', {class: 'error-box'}, 'Popraw daty w formacie dd.mm.rrrr (zaznaczone na czerwono).'));
            return;
        }
        const updated = {
            body: {
                sex: sex.value || null,
                birthDate: birthDate.isoValue() || null,
                heightCm: height.value ? Number(height.value) : null,
            },
            weights: weights.filter(entry => entry.date && entry.kg),
            syncIntervalMinutes: Math.round(Number(interval.value) * MINUTES_PER_HOUR),
            syncJitterMinutes: Number(jitter.value),
            killSwitch: settings.killSwitch,
        };
        try {
            await saveSettings(updated);
            replaceChildren(message, el('p', {class: 'ok-box'}, 'Zapisano. Kalorie wszystkich aktywności zostały przeliczone.'));
        } catch (error) {
            replaceChildren(message, el('div', {class: 'error-box'}, error.message, el('ul', {}, error.details.map(detail => el('li', {}, detail)))));
        }
    };

    replaceChildren(container,
        el('section', {class: 'card'},
            el('h2', {}, 'Dane do obliczania kalorii'),
            el('p', {class: 'hint'}, 'Kalorie liczy aplikacja (nie Strava) jako nadwyżkę ponad spoczynek — ile więcej spalono niż przez ten sam czas bez ruchu: '
                + 'z tętna, gdy aktywność je ma, inaczej z MET według rodzaju i prędkości. Każda aktywność używa wagi obowiązującej w jej dniu. Zmiana przelicza wszystkie aktywności.'),
            el('div', {class: 'form-grid'},
                el('label', {}, 'Płeć', sex), el('label', {}, 'Data urodzenia', birthDate),
                el('div', {class: 'field'}, el('span', {}, 'Wiek (dziś)'), age,
                    el('span', {class: 'hint'}, 'liczony z daty urodzenia; każda aktywność używa wieku z jej dnia')), el('label', {}, 'Wzrost (cm)', height)),
            el('h3', {}, 'Historia wagi'),
            el('table', {class: 'table'}, el('thead', {}, el('tr', {}, el('th', {}, 'Od dnia'), el('th', {}, 'Waga (kg)'), el('th'))), weightRows),
            el('button', {type: 'button', class: 'secondary', onclick: () => {
                weights.unshift({date: new Date().toISOString().slice(0, 10), kg: weights[0]?.kg ?? ''});
                renderWeights();
            }}, 'Dodaj wpis wagi'),
            el('p', {class: 'hint'}, `Własne przedziały MET mają: ${(view.metTypes ?? []).join(', ')}; pozostałe rodzaje używają wartości domyślnej.`)),
        el('section', {class: 'card'},
            el('h2', {}, 'Synchronizacja'),
            el('div', {class: 'form-grid'},
                el('label', {}, 'Co ile godzin', interval),
                el('label', {}, 'Losowe przesunięcie ± (min)', jitter))),
        el('div', {class: 'actions'}, el('button', {type: 'button', onclick: save}, 'Zapisz ustawienia')),
        message,
        el('section', {class: `card ${settings.killSwitch ? 'danger' : ''}`},
            el('h2', {}, 'Wyłącznik awaryjny'),
            el('p', {}, settings.killSwitch
                ? 'Włączony: aplikacja nie wysyła żadnych zapytań do Stravy. Przeglądanie, mapy i kalorie działają dalej.'
                : 'Wyłączony. Po włączeniu aplikacja natychmiast przestaje wysyłać jakiekolwiek zapytania do Stravy (także w trakcie synchronizacji).'),
            el('button', {type: 'button', class: settings.killSwitch ? 'secondary' : 'danger', onclick: async () => {
                await setKillSwitch(!settings.killSwitch);
                await refreshStatus();
                await render(container, {refreshStatus});
            }}, settings.killSwitch ? 'Wyłącz wyłącznik (pozwól synchronizować)' : 'Włącz wyłącznik awaryjny')));
}
