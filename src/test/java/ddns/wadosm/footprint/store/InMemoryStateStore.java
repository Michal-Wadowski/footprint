package ddns.wadosm.footprint.store;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class InMemoryStateStore implements StateStore {

    private final Map<String, Object> values = new HashMap<>();

    @Override
    public <T> Optional<T> get(String key, Class<T> type) {
        return Optional.ofNullable(values.get(key)).map(type::cast);
    }

    @Override
    public void put(String key, Object value) {
        values.put(key, value);
    }
}
