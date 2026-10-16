package ddns.wadosm.footprint.strava.http;

import jakarta.inject.Singleton;

import java.time.Duration;

@Singleton
public class Sleeper {

    public void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting between requests", e);
        }
    }
}
