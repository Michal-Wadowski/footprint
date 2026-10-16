package ddns.wadosm.footprint.store;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import jakarta.inject.Singleton;
import org.bson.Document;

import java.util.Optional;

@Singleton
public class MongoStateStore implements StateStore {

    private static final String ID = "_id";
    private static final String DATA = "data";

    private final MongoCollection<Document> collection;
    private final JsonCodec codec;

    public MongoStateStore(FootprintDatabase database, JsonCodec codec) {
        this.collection = database.collection(FootprintDatabase.STATE);
        this.codec = codec;
    }

    @Override
    public <T> Optional<T> get(String key, Class<T> type) {
        return Optional.ofNullable(collection.find(Filters.eq(ID, key)).first())
                .map(document -> codec.read(document.get(DATA, Document.class), type));
    }

    @Override
    public void put(String key, Object value) {
        collection.replaceOne(Filters.eq(ID, key), new Document(ID, key).append(DATA, codec.document(value)),
                new ReplaceOptions().upsert(true));
    }
}
