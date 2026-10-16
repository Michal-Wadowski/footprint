package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.StravaException;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Singleton;

/**
 * Raw transport to www.strava.com. Non-2xx responses are returned instead of thrown: a redirect or 401 is how Strava
 * reports an expired session. Nothing here is logged - requests carry the cookies.
 */
@Singleton
public class StravaHttp {

    private final HttpClient client;

    public StravaHttp(@Client(id = "strava") HttpClient client) {
        this.client = client;
    }

    public StravaResponse send(MutableHttpRequest<?> request) {
        try {
            return StravaResponse.of(client.toBlocking().exchange(request, String.class));
        } catch (HttpClientResponseException e) {
            return StravaResponse.of(e.getResponse());
        } catch (HttpClientException e) {
            // Only the type: the message of a client exception may quote the request
            throw new StravaException(ErrorCategory.NETWORK, "No response from Strava (" + e.getClass().getSimpleName() + ")", e);
        }
    }
}
