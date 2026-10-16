package ddns.wadosm.footprint.store;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Sorts;
import ddns.wadosm.footprint.strava.http.FailedResponseSink;
import ddns.wadosm.footprint.strava.session.Redactor;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * Responses that were rejected or did not parse, kept 30 days (TTL index) for fixing a parser. Bodies are redacted
 * again here, whoever passed them in.
 */
@Singleton
public class MongoFailedResponses implements FailedResponseSink {

    static final String AT = "at";
    private static final String NAME = "name";
    private static final String REASON = "reason";
    private static final String STATUS = "status";
    private static final String CONTENT_TYPE = "contentType";
    private static final String BODY = "body";
    // Keeps a document well below Mongo's 16 MB limit; the start of a page is what shows a block or a redesign
    private static final int MAX_BODY_CHARS = 1_000_000;

    private final MongoCollection<Document> collection;
    private final Redactor redactor;
    private final Clock clock;

    public MongoFailedResponses(FootprintDatabase database, Redactor redactor, Clock clock) {
        this.collection = database.collection(FootprintDatabase.FAILED_RESPONSES);
        this.redactor = redactor;
        this.clock = clock;
    }

    @Override
    public void keep(String name, String reason, int status, String contentType, String body) {
        String redacted = redactor.redact(body);
        collection.insertOne(new Document(NAME, name)
                .append(REASON, redactor.redact(reason))
                .append(STATUS, status)
                .append(CONTENT_TYPE, contentType)
                .append(BODY, redacted.length() > MAX_BODY_CHARS ? redacted.substring(0, MAX_BODY_CHARS) : redacted)
                .append(AT, Date.from(clock.instant())));
    }

    public List<FailedResponse> recent(int limit) {
        return collection.find().sort(Sorts.descending(AT)).limit(limit).into(new ArrayList<>()).stream()
                .map(document -> new FailedResponse(document.getObjectId("_id").toHexString(), document.getString(NAME),
                        document.getString(REASON), document.getInteger(STATUS, 0), document.getString(CONTENT_TYPE),
                        document.getString(BODY).length(), document.getDate(AT).toInstant()))
                .toList();
    }

    public Optional<String> body(String id) {
        if (!ObjectId.isValid(id)) {
            return Optional.empty();
        }
        return Optional.ofNullable(collection.find(new Document("_id", new ObjectId(id))).first())
                .map(document -> document.getString(BODY));
    }

    @Serdeable
    public record FailedResponse(String id, String name, String reason, int status, String contentType, int bodyChars, Instant at) {
    }
}
