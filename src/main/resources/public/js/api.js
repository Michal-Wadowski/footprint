// Access to the Footprint API. URLs are relative, so the app also works behind a path prefix (nginx /footprint/).

async function request(method, url, body) {
    const options = {method, headers: {Accept: 'application/json'}};
    if (body !== undefined) {
        options.headers['Content-Type'] = 'application/json';
        options.body = JSON.stringify(body);
    }
    const response = await fetch(url, options);
    const text = await response.text();
    const data = text ? JSON.parse(text) : {};
    if (!response.ok) {
        const error = new Error(data.message ?? `${response.status} ${response.statusText}`);
        error.details = data.details ?? [];
        throw error;
    }
    return data;
}

export const fetchActivities = parameters => request('GET', `api/activities?${parameters}`);
export const fetchTypes = () => request('GET', 'api/activities/types');
export const fetchActivity = id => request('GET', `api/activities/${id}`);
export const fetchRoute = async id => {
    const response = await fetch(`api/activities/${id}/route`, {headers: {Accept: 'application/json'}});
    return response.status === 404 ? null : response.json();
};
export const fetchStatus = () => request('GET', 'api/status');
export const startSync = () => request('POST', 'api/sync');
export const unblockSync = () => request('POST', 'api/sync/unblock');
export const saveSession = dump => request('POST', 'api/session', {dump});
export const fetchSettings = () => request('GET', 'api/settings');
export const saveSettings = settings => request('PUT', 'api/settings', settings);
export const setKillSwitch = on => request('POST', 'api/settings/kill-switch', {on});
export const fetchImport = () => request('GET', 'api/import');
export const startImport = (file, deleteAfter) => request('POST', 'api/import', {file, deleteAfter});
export const fetchReparse = () => request('GET', 'api/reparse');
export const startReparse = () => request('POST', 'api/reparse');
