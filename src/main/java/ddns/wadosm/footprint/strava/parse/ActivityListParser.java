package ddns.wadosm.footprint.strava.parse;

import io.micronaut.json.tree.JsonNode;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Parses {@code /athlete/training_activities} (docs/research.md §2). Only {@code *_raw} values are used; the formatted
 * ones depend on the account's units.
 */
@Singleton
@RequiredArgsConstructor
public class ActivityListParser {

    private static final String RESPONSE = "training_activities";
    // e.g. 2026-10-16T15:25:20+0000
    private static final DateTimeFormatter START_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ");
    private static final long MAX_UTC_OFFSET_SECONDS = 14 * 3600;

    private final ObjectMapper objectMapper;

    public ActivityListPage parse(String json) {
        JsonFields fields = new JsonFields(RESPONSE);
        JsonNode root = fields.parse(objectMapper, json);
        Optional<Long> page = fields.integral(root, "$", "page");
        Optional<Long> perPage = fields.integral(root, "$", "perPage");
        Optional<Long> total = fields.integral(root, "$", "total");
        List<ListedActivity> activities = new ArrayList<>();
        Map<Long, String> rawModels = new LinkedHashMap<>();
        fields.array(root, "$", "models").ifPresent(models -> {
            for (int index = 0; index < models.size(); index++) {
                JsonNode model = models.get(index);
                activity(fields, model, "$.models[" + index + "]").ifPresent(activity -> {
                    activities.add(activity);
                    rawModels.put(activity.id(), json(model));
                });
            }
        });
        fields.verify();
        return new ActivityListPage(page.orElseThrow().intValue(), perPage.orElseThrow().intValue(), total.orElseThrow().intValue(), activities,
                rawModels);
    }

    /**
     * Parses one stored model of a page again (raw payload of an activity).
     */
    public ListedActivity parseItem(String modelJson) {
        JsonFields fields = new JsonFields(RESPONSE + " item");
        Optional<ListedActivity> activity = activity(fields, fields.parse(objectMapper, modelJson), "$");
        fields.verify();
        return activity.orElseThrow();
    }

    private static Optional<ListedActivity> activity(JsonFields fields, JsonNode model, String path) {
        if (!model.isObject()) {
            fields.add(path + ": expected an object");
            return Optional.empty();
        }
        Optional<Long> id = fields.integral(model, path, "id");
        Optional<String> name = fields.string(model, path, "name");
        Optional<String> description = fields.nullableString(model, path, "description");
        Optional<String> sportType = fields.nonEmptyString(model, path, "sport_type");
        Optional<Instant> start = fields.string(model, path, "start_time").flatMap(text -> startTime(fields, path, text));
        Optional<Long> localStart = fields.integral(model, path, "start_date_local_raw");
        Optional<Double> distance = fields.number(model, path, "distance_raw");
        Optional<Long> moving = fields.integral(model, path, "moving_time_raw");
        Optional<Long> elapsed = fields.integral(model, path, "elapsed_time_raw");
        Optional<Double> elevationGain = fields.nullableNumber(model, path, "elevation_gain_raw");
        Optional<Boolean> hasLatlng = fields.bool(model, path, "has_latlng");
        Optional<Boolean> trainer = fields.bool(model, path, "trainer");
        Optional<Boolean> commute = fields.bool(model, path, "commute");
        Optional<Boolean> privateActivity = fields.bool(model, path, "private");
        Optional<String> visibility = fields.string(model, path, "visibility");
        Optional<Integer> offset = start.flatMap(utc -> localStart.map(local -> local - utc.getEpochSecond()))
                .filter(seconds -> {
                    boolean plausible = Math.abs(seconds) <= MAX_UTC_OFFSET_SECONDS;
                    if (!plausible) {
                        fields.add(path + ".start_date_local_raw: " + seconds + " s from start_time is no UTC offset");
                    }
                    return plausible;
                })
                .map(Long::intValue);
        if (fields.hasMismatches()) {
            return Optional.empty();
        }
        return Optional.of(new ListedActivity(id.orElseThrow(), name.orElseThrow(), description.orElse(""), sportType.orElseThrow(),
                start.orElseThrow(), offset.orElseThrow(), distance.orElseThrow(), moving.orElseThrow().intValue(),
                elapsed.orElseThrow().intValue(), elevationGain, hasLatlng.orElseThrow(), trainer.orElseThrow(), commute.orElseThrow(),
                privateActivity.orElseThrow(), visibility.orElseThrow()));
    }

    private String json(JsonNode model) {
        try {
            return objectMapper.writeValueAsString(model);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Optional<Instant> startTime(JsonFields fields, String path, String text) {
        try {
            return Optional.of(OffsetDateTime.parse(text, START_TIME).toInstant());
        } catch (DateTimeParseException e) {
            fields.add(path + ".start_time: unexpected format '" + text + "'");
            return Optional.empty();
        }
    }
}
