package ddns.wadosm.footprint.store;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import io.micronaut.context.annotation.Value;
import jakarta.inject.Singleton;
import org.bson.Document;

import java.util.concurrent.TimeUnit;

/**
 * The app's database. There is no migration tool (like dziennik): indexes are ensured here, idempotently, on startup,
 * and stored records tolerate missing fields.
 */
@Singleton
public class FootprintDatabase {

    static final String ACTIVITIES = "activities";
    static final String ROUTES = "routes";
    static final String RAW_PAYLOADS = "raw_payloads";
    static final String FAILED_RESPONSES = "failed_responses";
    static final String STATE = "state";
    static final long FAILED_RESPONSES_DAYS = 30;

    private final MongoDatabase database;

    public FootprintDatabase(MongoClient client, @Value("${footprint.mongodb.database}") String databaseName) {
        this.database = client.getDatabase(databaseName);
        ensureIndexes();
    }

    MongoCollection<Document> collection(String name) {
        return database.getCollection(name);
    }

    private void ensureIndexes() {
        MongoCollection<Document> activities = collection(ACTIVITIES);
        activities.createIndex(Indexes.descending(MongoActivityStore.START_TIME));
        activities.createIndex(Indexes.ascending(MongoActivityStore.SPORT_TYPE));
        activities.createIndex(Indexes.ascending(MongoActivityStore.LOCAL_DATE));
        collection(RAW_PAYLOADS).createIndex(Indexes.ascending(MongoActivityStore.ACTIVITY_ID));
        collection(FAILED_RESPONSES).createIndex(Indexes.ascending(MongoFailedResponses.AT),
                new IndexOptions().expireAfter(FAILED_RESPONSES_DAYS, TimeUnit.DAYS));
    }
}
