package ddns.wadosm.footprint.strava.session;

import io.micronaut.serde.annotation.Serdeable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Cookie jar in the order the browser sent the cookies.
 */
@Serdeable
public record Cookies(Map<String, String> values) {

    private static final String ATTRIBUTES_SEPARATOR = ";";
    private static final String NAME_VALUE_SEPARATOR = "=";
    private static final String COOKIES_JOINER = "; ";

    // Serialization omits empty maps, so a stored empty jar comes back without values
    public Cookies {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(Optional.ofNullable(values).orElseGet(Map::of)));
    }

    public static Cookies empty() {
        return new Cookies(Map.of());
    }

    /**
     * Parses a Cookie request header ({@code a=1; b=2}).
     */
    public static Cookies fromHeader(String header) {
        Map<String, String> parsed = new LinkedHashMap<>();
        Stream.of(header.split(ATTRIBUTES_SEPARATOR))
                .map(String::trim)
                .filter(nameValue -> nameValue.contains(NAME_VALUE_SEPARATOR))
                .forEach(nameValue -> put(parsed, nameValue));
        return new Cookies(parsed);
    }

    // The same cookie may be set several times in one response; like a browser, the last value wins
    public Cookies with(List<String> setCookieHeaders) {
        Map<String, String> merged = new LinkedHashMap<>(values);
        setCookieHeaders.stream()
                .map(setCookie -> setCookie.split(ATTRIBUTES_SEPARATOR)[0].trim())
                .filter(nameValue -> nameValue.contains(NAME_VALUE_SEPARATOR))
                .forEach(nameValue -> put(merged, nameValue));
        return new Cookies(merged);
    }

    public boolean contains(String name) {
        return values.containsKey(name);
    }

    public List<String> names() {
        return List.copyOf(values.keySet());
    }

    public Optional<String> header() {
        return values.isEmpty()
                ? Optional.empty()
                : Optional.of(values.entrySet().stream()
                        .map(cookie -> cookie.getKey() + NAME_VALUE_SEPARATOR + cookie.getValue())
                        .collect(Collectors.joining(COOKIES_JOINER)));
    }

    // Never print values: they grant access to the account
    @Override
    public String toString() {
        return "Cookies" + names();
    }

    private static void put(Map<String, String> cookies, String nameValue) {
        int separatorIndex = nameValue.indexOf(NAME_VALUE_SEPARATOR);
        cookies.put(nameValue.substring(0, separatorIndex).trim(), nameValue.substring(separatorIndex + 1).trim());
    }
}
