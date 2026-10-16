package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.strava.SchemaMismatchException;
import io.micronaut.json.tree.JsonNode;
import io.micronaut.serde.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Reads fields of a JSON response while collecting every mismatch with the expected schema, so one report lists all
 * differences instead of the first one only. {@link #verify()} throws when anything did not match.
 */
final class JsonFields {

    private final String responseName;
    private final List<String> mismatches = new ArrayList<>();

    JsonFields(String responseName) {
        this.responseName = responseName;
    }

    JsonNode parse(ObjectMapper objectMapper, String json) {
        try {
            JsonNode root = objectMapper.readValue(json, JsonNode.class);
            if (root == null || !root.isObject()) {
                throw mismatch("$", "expected a JSON object");
            }
            return root;
        } catch (IOException e) {
            throw new SchemaMismatchException(responseName, "not valid JSON (" + e.getClass().getSimpleName() + ")");
        }
    }

    Optional<JsonNode> array(JsonNode parent, String path, String field) {
        return required(parent, path, field, JsonNode::isArray, "an array", Function.identity());
    }

    Optional<JsonNode> optionalArray(JsonNode parent, String path, String field) {
        return Optional.ofNullable(parent.get(field)).flatMap(node -> array(parent, path, field));
    }

    Optional<String> string(JsonNode parent, String path, String field) {
        return required(parent, path, field, JsonNode::isString, "a string", JsonNode::getStringValue);
    }

    Optional<String> nonEmptyString(JsonNode parent, String path, String field) {
        Optional<String> value = string(parent, path, field);
        value.filter(String::isBlank).ifPresent(blank -> mismatches.add(path + "." + field + ": expected a non-empty string"));
        return value.filter(text -> !text.isBlank());
    }

    // Present but possibly null, e.g. an empty description
    Optional<String> nullableString(JsonNode parent, String path, String field) {
        JsonNode node = parent.get(field);
        if (node == null) {
            mismatches.add(path + "." + field + ": missing");
            return Optional.empty();
        }
        return node.isNull() ? Optional.empty() : string(parent, path, field);
    }

    Optional<Long> integral(JsonNode parent, String path, String field) {
        return required(parent, path, field, node -> node.isNumber() && isIntegral(node), "an integer", JsonNode::getLongValue);
    }

    Optional<Double> number(JsonNode parent, String path, String field) {
        return required(parent, path, field, JsonNode::isNumber, "a number", JsonNode::getDoubleValue);
    }

    Optional<Double> nullableNumber(JsonNode parent, String path, String field) {
        JsonNode node = parent.get(field);
        if (node == null) {
            mismatches.add(path + "." + field + ": missing");
            return Optional.empty();
        }
        return node.isNull() ? Optional.empty() : number(parent, path, field);
    }

    Optional<Boolean> bool(JsonNode parent, String path, String field) {
        return required(parent, path, field, JsonNode::isBoolean, "a boolean", JsonNode::getBooleanValue);
    }

    void add(String mismatch) {
        mismatches.add(mismatch);
    }

    boolean hasMismatches() {
        return !mismatches.isEmpty();
    }

    void verify() {
        if (!mismatches.isEmpty()) {
            throw new SchemaMismatchException(responseName, mismatches);
        }
    }

    SchemaMismatchException mismatch(String path, String problem) {
        mismatches.add(path + ": " + problem);
        return new SchemaMismatchException(responseName, mismatches);
    }

    private <T> Optional<T> required(JsonNode parent, String path, String field, Predicate<JsonNode> type,
                                     String expected, Function<JsonNode, T> value) {
        JsonNode node = parent.get(field);
        if (node == null) {
            mismatches.add(path + "." + field + ": missing");
            return Optional.empty();
        }
        if (!type.test(node)) {
            mismatches.add(path + "." + field + ": expected " + expected);
            return Optional.empty();
        }
        return Optional.of(value.apply(node));
    }

    private static boolean isIntegral(JsonNode node) {
        double value = node.getDoubleValue();
        return value == Math.rint(value);
    }
}
