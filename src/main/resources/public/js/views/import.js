import {fetchImport, fetchReparse, startImport, startReparse} from '../api.js';
import {details, el, empty, errorBox, replaceChildren} from '../dom.js';
import {formatInstant} from '../format.js';

const POLL_MS = 2000;
const BYTES_PER_MB = 1024 * 1024;

let pollTimer = null;

export async function render(container) {
    clearTimeout(pollTimer);
    let importView;
    let reparse;
    try {
        [importView, reparse] = await Promise.all([fetchImport(), fetchReparse()]);
    } catch (error) {
        replaceChildren(container, errorBox(error));
        return;
    }
    const status = importView.status;
    const message = el('div', {class: 'message'});
    const deleteAfter = el('input', {type: 'checkbox', checked: true});
    const files = importView.files ?? [];
    replaceChildren(container,
        el('section', {class: 'card'},
            el('h2', {}, 'Import eksportu Stravy'),
            el('p', {class: 'hint'}, 'Umieść ZIP z „Pobierz swoje dane” w katalogu importu na serwerze (minipc: /mnt/data/footprint/import). '
                + 'Import niczego nie wysyła do Stravy. Najpierw sprawdzany jest cały plik; przy błędzie nic nie zostaje zapisane. '
                + 'Aktywności już zsynchronizowane ze strava.com nie są nadpisywane, ponowny import niczego nie dubluje.'),
            files.length ? el('ul', {class: 'files'}, files.map(file => el('li', {},
                `${file.name} (${(file.bytes / BYTES_PER_MB).toFixed(1)} MB) `,
                el('button', {type: 'button', disabled: Boolean(status.running), onclick: async () => {
                    try {
                        await startImport(file.name, deleteAfter.checked);
                        await render(container);
                    } catch (error) {
                        replaceChildren(message, errorBox(error));
                    }
                }}, 'Importuj')))) : empty('Brak plików ZIP w katalogu importu.'),
            el('label', {class: 'checkbox'}, deleteAfter, ' usuń plik ZIP po udanym imporcie'),
            message,
            jobDetails(status, outcome => outcome.result
                ? `zaimportowano ${outcome.result.report.imported} z ${outcome.result.report.rows}, pominięto (już ze strava.com) `
                + `${outcome.result.report.skipped}${outcome.result.deleted ? ', plik usunięty' : ''}`
                : null)),
        el('section', {class: 'card'},
            el('h2', {}, 'Ponowne parsowanie'),
            el('p', {class: 'hint'}, 'Odtwarza aktywności i trasy z zapisanych surowych odpowiedzi i plików, np. po poprawce parsera — bez '
                + 'pobierania czegokolwiek ze Stravy.'),
            el('button', {type: 'button', class: 'secondary', disabled: Boolean(reparse.running), onclick: async () => {
                await startReparse();
                await render(container);
            }}, 'Parsuj ponownie wszystkie aktywności'),
            jobDetails(reparse, outcome => outcome.result
                ? `przeparsowano ${outcome.result.reparsed} z ${outcome.result.activities}, błędów: ${outcome.result.failed}`
                + ((outcome.result.failures ?? []).length ? ` (${outcome.result.failures.join('; ')})` : '')
                : null)));
    if (status.running || reparse.running) {
        pollTimer = setTimeout(() => {
            if (location.hash.startsWith('#import')) {
                render(container);
            }
        }, POLL_MS);
    }
}

function jobDetails(status, describe) {
    return details([
        ['W toku', status.running ? `${status.running}: ${status.done} / ${status.total || '?'}` : null],
        ['Ostatnio', status.last ? `${status.last.label}, ${formatInstant(status.last.at)}` : null],
        ['Wynik', status.last ? (status.last.error ? `błąd: ${status.last.error}` : describe(status.last)) : null],
    ]);
}
