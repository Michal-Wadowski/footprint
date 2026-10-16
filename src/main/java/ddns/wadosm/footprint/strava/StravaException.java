package ddns.wadosm.footprint.strava;

import lombok.Getter;

/**
 * A failed access to Strava. Messages never contain cookies or tokens.
 */
@Getter
public class StravaException extends RuntimeException {

    private final ErrorCategory category;

    public StravaException(ErrorCategory category, String message) {
        super(message);
        this.category = category;
    }

    public StravaException(ErrorCategory category, String message, Throwable cause) {
        super(message, cause);
        this.category = category;
    }
}
