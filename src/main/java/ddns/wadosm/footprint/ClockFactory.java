package ddns.wadosm.footprint;

import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;

import java.time.Clock;
import java.util.random.RandomGenerator;

@Factory
class ClockFactory {

    // Activity dates follow the local calendar (TZ=Europe/Warsaw in the container)
    @Singleton
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    // Delays and schedule jitter; a bean so tests can make them deterministic
    @Singleton
    RandomGenerator random() {
        return RandomGenerator.getDefault();
    }
}
