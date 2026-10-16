package ddns.wadosm.footprint.activity;

import java.time.Instant;

/**
 * @param content already redacted (no cookies or tokens)
 */
public record RawPayload(long activityId, PayloadKind kind, Instant capturedAt, String content) {

    @Override
    public String toString() {
        return "RawPayload[" + activityId + ", " + kind + ", " + content.length() + " chars]";
    }
}
