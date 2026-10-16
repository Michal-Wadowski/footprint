import {isoToPolishDate, polishDateToIso} from './format.js';

// Small DOM helpers. Text is always set as text, never as HTML, so data from Strava cannot inject markup.

export function el(tag, attributes = {}, ...children) {
    const element = document.createElement(tag);
    for (const [name, value] of Object.entries(attributes)) {
        if (value === undefined || value === null || value === false) {
            continue;
        }
        if (name.startsWith('on') && typeof value === 'function') {
            element.addEventListener(name.slice(2).toLowerCase(), value);
        } else if (name === 'class') {
            element.className = value;
        } else if (name === 'value') {
            element.value = value;
        } else {
            element.setAttribute(name, value === true ? '' : value);
        }
    }
    append(element, children);
    return element;
}

// Children may be nested arrays (e.g. pairs of elements built by map), so they are flattened fully
function append(parent, children) {
    for (const child of children.flat(Infinity)) {
        if (child === undefined || child === null || child === false) {
            continue;
        }
        parent.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
}

export function replaceChildren(parent, ...children) {
    parent.replaceChildren();
    append(parent, children);
}

export function empty(message = 'Brak danych') {
    return el('p', {class: 'empty'}, message);
}

export function errorBox(error) {
    return el('p', {class: 'error-box'}, `Błąd: ${error.message ?? error}`);
}

/** Label/value list; empty values are skipped. */
export function details(rows) {
    return el('dl', {class: 'details'}, rows
        .filter(([, value]) => value !== undefined && value !== null && value !== '')
        .map(([label, value]) => [el('dt', {}, label), el('dd', {}, value)]));
}

/**
 * Date field in Polish notation (dd.mm.rrrr). The browser's own date picker follows the browser's language and cannot
 * be switched to Polish by the page, so this is a text field. {@code isoValue()} gives "2026-10-16", '' when empty and
 * null when the text is not a valid date (the field is then marked invalid).
 */
export function dateInput(iso, {label, onchange} = {}) {
    const input = el('input', {type: 'text', class: 'date-input', inputmode: 'numeric', placeholder: 'dd.mm.rrrr', maxlength: 10,
        value: isoToPolishDate(iso), 'aria-label': label, autocomplete: 'off'});
    input.isoValue = () => input.value.trim() === '' ? '' : polishDateToIso(input.value);
    const check = () => {
        const value = input.isoValue();
        input.classList.toggle('invalid', value === null);
        return value;
    };
    input.addEventListener('input', check);
    input.addEventListener('change', () => {
        const value = check();
        if (value !== null && onchange) {
            onchange(value);
        }
    });
    return input;
}
