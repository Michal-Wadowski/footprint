package ddns.wadosm.footprint.store;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOneModel;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.Updates;
import com.mongodb.client.model.WriteModel;
import ddns.wadosm.footprint.activity.Activity;
import ddns.wadosm.footprint.activity.PayloadKind;
import ddns.wadosm.footprint.activity.RawPayload;
import ddns.wadosm.footprint.activity.Route;
import ddns.wadosm.footprint.calories.Calories;
import jakarta.inject.Singleton;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Activities keep the model as JSON under "data", with copies of the fields used to filter and sort at the top level.
 * Routes and raw payloads (gzipped, they are large) live in their own collections, keyed by the Strava id.
 */
@Singleton
public class MongoActivityStore implements ActivityStore {

    static final String START_TIME = "startTime";
    static final String SPORT_TYPE = "sportType";
    static final String LOCAL_DATE = "localDate";
    static final String ACTIVITY_ID = "activityId";
    private static final String ID = "_id";
    private static final String DATA = "data";
    private static final String DISTANCE = "distance";
    private static final String MOVING = "moving";
    private static final String KCAL = "kcal";
    private static final String NAME = "name";
    private static final String SEARCH = "search";
    private static final String KIND = "kind";
    private static final String CAPTURED_AT = "capturedAt";
    private static final String GZIP = "gzip";
    private static final String COUNT = "count";
    private static final String CALORIES_FIELD = DATA + ".calories";
    private static final String PAYLOAD_ID_SEPARATOR = ":";
    private static final String ROUTE_TIME = DATA + ".time";
    private static final String SPAN = "span";

    private final MongoCollection<Document> activities;
    private final MongoCollection<Document> routes;
    private final MongoCollection<Document> payloads;
    private final JsonCodec codec;

    public MongoActivityStore(FootprintDatabase database, JsonCodec codec) {
        this.activities = database.collection(FootprintDatabase.ACTIVITIES);
        this.routes = database.collection(FootprintDatabase.ROUTES);
        this.payloads = database.collection(FootprintDatabase.RAW_PAYLOADS);
        this.codec = codec;
    }

    @Override
    public Optional<Activity> find(long id) {
        return Optional.ofNullable(activities.find(Filters.eq(ID, id)).first()).map(this::activity);
    }

    @Override
    public Map<Long, Activity> find(Collection<Long> ids) {
        return activities.find(Filters.in(ID, ids)).into(new ArrayList<>()).stream()
                .map(this::activity)
                .collect(Collectors.toMap(Activity::id, Function.identity()));
    }

    @Override
    public List<Activity> all() {
        return activities.find().sort(Sorts.descending(START_TIME)).into(new ArrayList<>()).stream().map(this::activity).toList();
    }

    @Override
    public ActivitySearchResult search(ActivityQuery query) {
        Bson filter = filter(query);
        List<Activity> page = activities.find(filter)
                .sort(sort(query.sort()))
                .skip(query.offset())
                .limit(query.limit())
                .into(new ArrayList<>()).stream()
                .map(this::activity)
                .toList();
        Document totals = Optional.ofNullable(activities.aggregate(List.of(
                Aggregates.match(filter),
                Aggregates.group(null,
                        Accumulators.sum(COUNT, 1),
                        Accumulators.sum(DISTANCE, "$" + DISTANCE),
                        Accumulators.sum(MOVING, "$" + MOVING),
                        Accumulators.sum(KCAL, "$" + KCAL)))).first()).orElseGet(Document::new);
        return new ActivitySearchResult(page, new ActivitySearchResult.Totals(
                totals.getInteger(COUNT, 0),
                number(totals.get(DISTANCE)),
                (long) number(totals.get(MOVING)),
                number(totals.get(KCAL))));
    }

    @Override
    public List<String> sportTypes() {
        return activities.distinct(SPORT_TYPE, String.class).into(new ArrayList<>()).stream().sorted().toList();
    }

    @Override
    public Optional<Route> route(long activityId) {
        return Optional.ofNullable(routes.find(Filters.eq(ID, activityId)).first())
                .map(document -> codec.read(document.get(DATA, Document.class), Route.class));
    }

    @Override
    public Map<Long, Integer> routeSpans(Collection<Long> activityIds) {
        return routes.aggregate(List.of(
                        Aggregates.match(Filters.in(ID, activityIds)),
                        Aggregates.project(new Document(SPAN, new Document("$subtract", List.of(
                                new Document("$arrayElemAt", List.of("$" + ROUTE_TIME, -1)),
                                new Document("$arrayElemAt", List.of("$" + ROUTE_TIME, 0))))))))
                .into(new ArrayList<>()).stream()
                .filter(document -> document.get(SPAN) != null)
                .collect(Collectors.toMap(document -> document.getLong(ID), document -> ((Number) document.get(SPAN)).intValue()));
    }

    @Override
    public List<RawPayload> payloads(long activityId) {
        return payloads.find(Filters.eq(ACTIVITY_ID, activityId)).into(new ArrayList<>()).stream()
                .map(document -> new RawPayload(
                        document.getLong(ACTIVITY_ID),
                        PayloadKind.valueOf(document.getString(KIND)),
                        document.getDate(CAPTURED_AT).toInstant(),
                        gunzip(document.get(GZIP, Binary.class).getData())))
                .toList();
    }

    @Override
    public void save(List<ActivityBundle> bundles) {
        if (bundles.isEmpty()) {
            return;
        }
        List<WriteModel<Document>> payloadWrites = bundles.stream()
                .flatMap(bundle -> bundle.payloads().stream())
                .map(payload -> (WriteModel<Document>) new ReplaceOneModel<>(Filters.eq(ID, payloadId(payload)), payloadDocument(payload),
                        new ReplaceOptions().upsert(true)))
                .toList();
        if (!payloadWrites.isEmpty()) {
            payloads.bulkWrite(payloadWrites);
        }
        List<WriteModel<Document>> routeWrites = bundles.stream()
                .flatMap(bundle -> bundle.route().stream())
                .map(route -> (WriteModel<Document>) new ReplaceOneModel<>(Filters.eq(ID, route.activityId()),
                        new Document(ID, route.activityId()).append(DATA, codec.document(route)), new ReplaceOptions().upsert(true)))
                .toList();
        if (!routeWrites.isEmpty()) {
            routes.bulkWrite(routeWrites);
        }
        List<Long> withoutRoute = bundles.stream().filter(bundle -> bundle.route().isEmpty()).map(bundle -> bundle.activity().id()).toList();
        if (!withoutRoute.isEmpty()) {
            routes.deleteMany(Filters.in(ID, withoutRoute));
        }
        // Activities last: an activity is only visible once everything it refers to is written
        activities.bulkWrite(bundles.stream()
                .map(bundle -> (WriteModel<Document>) new ReplaceOneModel<>(Filters.eq(ID, bundle.activity().id()),
                        activityDocument(bundle.activity()), new ReplaceOptions().upsert(true)))
                .toList());
    }

    @Override
    public void update(List<Activity> updated) {
        if (!updated.isEmpty()) {
            activities.bulkWrite(updated.stream()
                    .map(activity -> (WriteModel<Document>) new ReplaceOneModel<>(Filters.eq(ID, activity.id()), activityDocument(activity)))
                    .toList());
        }
    }

    @Override
    public void updateCalories(Map<Long, Calories> calories) {
        if (calories.isEmpty()) {
            return;
        }
        activities.bulkWrite(calories.entrySet().stream()
                .map(entry -> (WriteModel<Document>) new UpdateOneModel<Document>(Filters.eq(ID, entry.getKey()), Updates.combine(
                        Updates.set(CALORIES_FIELD, codec.document(entry.getValue())),
                        Updates.set(KCAL, entry.getValue().kcal().orElse(null)))))
                .toList());
    }

    private Document activityDocument(Activity activity) {
        return new Document(ID, activity.id())
                .append(START_TIME, Date.from(activity.startTime()))
                .append(LOCAL_DATE, activity.localDate().toString())
                .append(SPORT_TYPE, activity.sportType())
                .append(DISTANCE, activity.distanceMeters())
                .append(MOVING, activity.movingSeconds())
                .append(KCAL, activity.calories().flatMap(Calories::kcal).orElse(null))
                .append(NAME, SearchText.normalize(activity.name()))
                .append(SEARCH, SearchText.normalize(activity.name() + " " + activity.description()))
                .append(DATA, codec.document(activity));
    }

    private Activity activity(Document document) {
        return codec.read(document.get(DATA, Document.class), Activity.class);
    }

    private static Bson filter(ActivityQuery query) {
        List<Bson> filters = new ArrayList<>();
        SearchText.words(query.text()).forEach(word -> filters.add(Filters.regex(SEARCH, Pattern.quote(word))));
        if (!query.sportTypes().isEmpty()) {
            filters.add(Filters.in(SPORT_TYPE, query.sportTypes()));
        }
        query.from().ifPresent(from -> filters.add(Filters.gte(LOCAL_DATE, from.toString())));
        query.to().ifPresent(to -> filters.add(Filters.lte(LOCAL_DATE, to.toString())));
        return filters.isEmpty() ? Filters.empty() : Filters.and(filters);
    }

    private static Bson sort(ActivitySort sort) {
        Bson primary = switch (sort) {
            case DATE_DESC -> Sorts.descending(START_TIME);
            case DATE_ASC -> Sorts.ascending(START_TIME);
            case DISTANCE_DESC -> Sorts.descending(DISTANCE);
            case DISTANCE_ASC -> Sorts.ascending(DISTANCE);
            case DURATION_DESC -> Sorts.descending(MOVING);
            case DURATION_ASC -> Sorts.ascending(MOVING);
            case CALORIES_DESC -> Sorts.descending(KCAL);
            case CALORIES_ASC -> Sorts.ascending(KCAL);
            case NAME_ASC -> Sorts.ascending(NAME);
        };
        return Sorts.orderBy(primary, Sorts.descending(START_TIME));
    }

    private static Document payloadDocument(RawPayload payload) {
        return new Document(ID, payloadId(payload))
                .append(ACTIVITY_ID, payload.activityId())
                .append(KIND, payload.kind().name())
                .append(CAPTURED_AT, Date.from(payload.capturedAt()))
                .append(GZIP, new Binary(gzip(payload.content())));
    }

    private static String payloadId(RawPayload payload) {
        return payload.activityId() + PAYLOAD_ID_SEPARATOR + payload.kind().name();
    }

    private static double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    private static byte[] gzip(String text) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream output = new GZIPOutputStream(bytes)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static String gunzip(byte[] compressed) {
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
