// Run with: node --test "src/test/js/*.test.mjs"
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ageOn, isoToPolishDate, pageRanges, polishDateToIso, formatDistance, formatDuration, formatTotalDuration, formatKcal, formatSpeed, routeSegments, sportLabel} from '../../main/resources/public/js/format.js';

// Intl puts a no-break space between number and unit in some locales' data, so spaces are normalised
const plain = text => text.replace(/\s/g, ' ');

test('durations use minutes:seconds and add hours when needed', () => {
    assert.equal(formatDuration(3554), '59:14');
    assert.equal(formatDuration(3761), '1:02:41');
    assert.equal(formatDuration(5), '0:05');
});

test('totals of many activities count hours and minutes', () => {
    assert.equal(plain(formatTotalDuration(5568540)), '1546 h 49 min');
    assert.equal(formatTotalDuration(600), '10 min');
});

test('distances switch from metres to kilometres', () => {
    assert.equal(plain(formatDistance(9807.2)), '9,81 km');
    assert.equal(plain(formatDistance(850)), '850 m');
});

test('foot sports show pace, others speed', () => {
    assert.equal(formatSpeed('Run', 2.7595), '6:02 /km');
    assert.equal(plain(formatSpeed('Ride', 5.4935)), '19,8 km/h');
    assert.equal(formatSpeed('Walk', 0), '—');
});

test('calories without a value show a dash', () => {
    assert.equal(formatKcal({method: 'NONE'}), '—');
    assert.equal(plain(formatKcal({kcal: 677.23, method: 'MET'})), '677 kcal');
});

test('unknown sport types keep their name', () => {
    assert.equal(sportLabel('Run'), 'Bieg');
    assert.equal(sportLabel('Yoga'), 'Yoga');
});

test('route splits into visible and hidden parts sharing boundary points', () => {
    const route = {latitude: [1, 2, 3, 4, 5], longitude: [10, 20, 30, 40, 50], hidden: [true, true, false, false, true]};

    assert.deepEqual(routeSegments(route), [
        {hidden: true, points: [[1, 10], [2, 20], [3, 30]]},
        {hidden: false, points: [[3, 30], [4, 40], [5, 50]]},
        {hidden: true, points: [[5, 50]]},
    ]);
});

test('a pause breaks the route and gets its own part', () => {
    const route = {latitude: [1, 2, 3, 4], longitude: [10, 20, 30, 40], hidden: [false, false, false, false], time: [0, 1, 400, 401]};

    assert.deepEqual(routeSegments(route), [
        {hidden: false, points: [[1, 10], [2, 20]]},
        {hidden: false, pause: true, points: [[2, 20], [3, 30]]},
        {hidden: false, points: [[3, 30], [4, 40]]},
    ]);
});

test('route without privacy flags is one visible part', () => {
    assert.deepEqual(routeSegments({latitude: [1, 2], longitude: [3, 4]}), [{hidden: false, points: [[1, 3], [2, 4]]}]);
});

test('age counts full years up to the date', () => {
    assert.equal(ageOn('1986-10-17', new Date(2026, 9, 16)), 39);
    assert.equal(ageOn('1986-10-16', new Date(2026, 9, 16)), 40);
});

test('dates convert between ISO and Polish notation', () => {
    assert.equal(isoToPolishDate('2026-10-06'), '06.10.2026');
    assert.equal(polishDateToIso('6.10.2026'), '2026-10-06');
    assert.equal(polishDateToIso(' 29.12.1986 '), '1986-12-29');
    assert.equal(polishDateToIso('31.02.2026'), null);
    assert.equal(polishDateToIso('2026-10-06'), null);
});

test('pager shows first, last and the pages around the current one', () => {
    const pages = pageRanges(1247, 50, 10).map(range => range && range.page);

    assert.deepEqual(pages, [1, null, 8, 9, 10, 11, 12, null, 25]);
    assert.deepEqual(pageRanges(1247, 50, 25).at(-1), {page: 25, from: 1201, to: 1247});
    assert.deepEqual(pageRanges(1247, 50, 1).map(range => range && range.page), [1, 2, 3, null, 25]);
});

test('pager has one page for few or no items', () => {
    assert.deepEqual(pageRanges(7, 50, 1), [{page: 1, from: 1, to: 7}]);
    assert.deepEqual(pageRanges(0, 50, 1), [{page: 1, from: 1, to: 0}]);
});
