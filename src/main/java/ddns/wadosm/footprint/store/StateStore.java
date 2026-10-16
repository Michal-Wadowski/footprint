package ddns.wadosm.footprint.store;

import java.util.Optional;

/**
 * Small single documents: settings, sync state, notification state.
 */
public interface StateStore {

    <T> Optional<T> get(String key, Class<T> type);

    void put(String key, Object value);
}
