package ddns.wadosm.footprint.store;

import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * The single place where stored records are converted to and from Mongo documents (through JSON).
 */
@Singleton
@RequiredArgsConstructor
public class JsonCodec {

    private static final JsonWriterSettings PLAIN_JSON = JsonWriterSettings.builder().outputMode(JsonMode.RELAXED).build();

    private final ObjectMapper objectMapper;

    public String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot serialize " + value.getClass().getSimpleName(), e);
        }
    }

    public <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read stored " + type.getSimpleName(), e);
        }
    }

    public Document document(Object value) {
        return Document.parse(json(value));
    }

    public <T> T read(Document document, Class<T> type) {
        return read(document.toJson(PLAIN_JSON), type);
    }
}
