package ddns.wadosm.footprint.strava.http;

/**
 * Keeps a rejected or unparseable response for debugging. Implementations must store it redacted.
 */
public interface FailedResponseSink {

    void keep(String name, String reason, int status, String contentType, String body);
}
