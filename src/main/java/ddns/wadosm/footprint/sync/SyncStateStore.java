package ddns.wadosm.footprint.sync;

import ddns.wadosm.footprint.store.StateStore;

final class SyncStateStore {

    static final String KEY = "sync";

    private SyncStateStore() {
    }

    static SyncState load(StateStore stateStore) {
        return stateStore.get(KEY, SyncState.class).orElseGet(SyncState::initial);
    }

    static void save(StateStore stateStore, SyncState state) {
        stateStore.put(KEY, state);
    }
}
