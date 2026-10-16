package ddns.wadosm.footprint.strava;

import lombok.Getter;

import java.util.List;

/**
 * A response does not match the expected structure; {@link #getMismatches()} lists every difference found.
 */
@Getter
public class SchemaMismatchException extends StravaException {

    private final String responseName;
    private final List<String> mismatches;

    public SchemaMismatchException(String responseName, List<String> mismatches) {
        super(ErrorCategory.SCHEMA_CHANGED, responseName + " changed: " + String.join("; ", mismatches));
        this.responseName = responseName;
        this.mismatches = List.copyOf(mismatches);
    }

    public SchemaMismatchException(String responseName, String mismatch) {
        this(responseName, List.of(mismatch));
    }
}
