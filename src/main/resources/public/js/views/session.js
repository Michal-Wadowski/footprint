import {saveSession} from '../api.js';
import {details, el, replaceChildren} from '../dom.js';
import {formatInstant} from '../format.js';

export function render(container, {status, refreshStatus}) {
    const message = el('div', {class: 'message'});
    const input = el('textarea', {rows: 12, spellcheck: 'false', autocomplete: 'off',
        placeholder: "curl 'https://www.strava.com/athlete/training' -H 'User-Agent: …' -H 'Cookie: …'"});
    const session = status?.sync?.session;
    replaceChildren(container,
        el('section', {class: 'card'},
            el('h2', {}, 'Sesja Strava'),
            session ? details([
                ['Obecna sesja wklejona', formatInstant(session.pastedAt)],
                ['Ostatnio zaakceptowana', formatInstant(session.lastAcceptedAt)],
                ['Stan', status.sync.state.sessionExpired ? 'wygasła' : 'aktywna'],
            ]) : el('p', {}, 'Brak zapisanej sesji.'),
            el('h3', {}, 'Jak skopiować sesję'),
            el('ol', {},
                el('li', {}, 'Zaloguj się na strava.com w przeglądarce (ręcznie — aplikacja nigdy się nie loguje).'),
                el('li', {}, 'Otwórz Narzędzia deweloperskie → Sieć (F12) i wejdź na „Moje aktywności” (strava.com/athlete/training).'),
                el('li', {}, 'Kliknij prawym przyciskiem zapytanie „training_activities” lub „training” → Kopiuj → Kopiuj jako cURL (POSIX). '
                    + 'Działa też „Kopiuj nagłówki zapytania”.'),
                el('li', {}, 'Wklej poniżej i zapisz.')),
            el('p', {class: 'hint'}, 'Wklejony tekst zawiera ciasteczka dające dostęp do konta. Aplikacja zapisuje je w pliku dostępnym tylko '
                + 'dla niej, nigdy ich nie pokazuje ani nie loguje; zwraca tylko nazwy ciasteczek.'),
            input,
            el('div', {class: 'actions'}, el('button', {type: 'button', onclick: async () => {
                try {
                    const stored = await saveSession(input.value);
                    input.value = '';
                    replaceChildren(message, el('p', {class: 'ok-box'}, `Zapisano sesję (ciasteczka: ${(stored.cookieNames ?? []).join(', ')}). `
                        + 'Synchronizacja może zostać wznowiona.'));
                    await refreshStatus();
                } catch (error) {
                    replaceChildren(message, el('p', {class: 'error-box'}, `Nie zapisano: ${error.message}`));
                }
            }}, 'Zapisz sesję')),
            message));
}
