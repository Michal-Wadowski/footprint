package ddns.wadosm.footprint.strava.parse;

import io.micronaut.json.tree.JsonNode;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Parses the two {@code /activities/{id}/streams} responses the activity page loads (docs/research.md §3): one with
 * latlng + privacy, one with the other series. A series without data is missing from the response, not null.
 */
@Singleton
@RequiredArgsConstructor
public class StreamsParser {

    private static final int VISIBLE = 0;
    // The only other value observed: points of the hidden start/end. Anything else is not guessed at.
    private static final int HIDDEN = 2;
    private static final Set<Integer> KNOWN_PRIVACY_VALUES = Set.of(VISIBLE, HIDDEN);
    private static final int LAT_LNG_PAIR = 2;

    private final ObjectMapper objectMapper;

    /**
     * @param latlngJson empty for an activity without GPS, whose page does not ask for it
     */
    public ActivityStreams parse(long activityId, Optional<String> latlngJson, String otherJson) {
        JsonFields fields = new JsonFields("streams of activity " + activityId);
        JsonNode other = fields.parse(objectMapper, otherJson);
        List<Integer> time = series(fields, other, "time", true, JsonNode::isNumber, node -> node.getIntValue());
        List<Double> distance = series(fields, other, "distance", true, JsonNode::isNumber, JsonNode::getDoubleValue);
        List<Double> altitude = series(fields, other, "altitude", false, JsonNode::isNumber, JsonNode::getDoubleValue);
        List<Integer> heartRate = series(fields, other, "heartrate", false, JsonNode::isNumber, node -> node.getIntValue());
        List<Integer> cadence = series(fields, other, "cadence", false, JsonNode::isNumber, node -> node.getIntValue());
        List<Double> latitude = new ArrayList<>();
        List<Double> longitude = new ArrayList<>();
        List<Boolean> hidden = new ArrayList<>();
        latlngJson.ifPresent(json -> {
            JsonNode route = fields.parse(objectMapper, json);
            fields.array(route, "$", "latlng").ifPresent(points -> points.values().forEach(point -> {
                if (point.isArray() && point.size() == LAT_LNG_PAIR && point.get(0).isNumber() && point.get(1).isNumber()) {
                    latitude.add(point.get(0).getDoubleValue());
                    longitude.add(point.get(1).getDoubleValue());
                } else {
                    fields.add("$.latlng[" + latitude.size() + "]: expected [lat, lng]");
                }
            }));
            series(fields, route, "privacy", true, node -> node.isNumber() && KNOWN_PRIVACY_VALUES.contains(node.getIntValue()),
                    node -> node.getIntValue() == HIDDEN).forEach(hidden::add);
        });
        int points = time.size();
        sameLength(fields, points, "distance", distance, true);
        sameLength(fields, points, "altitude", altitude, false);
        sameLength(fields, points, "heartrate", heartRate, false);
        sameLength(fields, points, "cadence", cadence, false);
        latlngJson.ifPresent(json -> {
            sameLength(fields, points, "latlng", latitude, true);
            sameLength(fields, points, "privacy", hidden, true);
        });
        fields.verify();
        return new ActivityStreams(latitude, longitude, hidden, time, distance, altitude, heartRate, cadence);
    }

    private static <T> List<T> series(JsonFields fields, JsonNode parent, String name, boolean required,
                                      Predicate<JsonNode> valid, Function<JsonNode, T> value) {
        Optional<JsonNode> array = required ? fields.array(parent, "$", name) : fields.optionalArray(parent, "$", name);
        List<T> values = new ArrayList<>();
        array.ifPresent(nodes -> {
            for (int index = 0; index < nodes.size(); index++) {
                JsonNode node = nodes.get(index);
                if (!valid.test(node)) {
                    fields.add("$." + name + "[" + index + "]: unexpected value " + node);
                    return;
                }
                values.add(value.apply(node));
            }
        });
        return values;
    }

    private static void sameLength(JsonFields fields, int points, String name, List<?> series, boolean required) {
        if ((required || !series.isEmpty()) && series.size() != points) {
            fields.add("$." + name + ": " + series.size() + " values for " + points + " points");
        }
    }
}
