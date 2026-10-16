package ddns.wadosm.footprint.strava.session;

/**
 * The pasted text is not a usable Strava request. Messages name what is missing, never cookie values.
 */
public class InvalidRequestDumpException extends RuntimeException {

    public InvalidRequestDumpException(String message) {
        super(message);
    }
}
