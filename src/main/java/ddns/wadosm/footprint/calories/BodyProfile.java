package ddns.wadosm.footprint.calories;

import io.micronaut.serde.annotation.Serdeable;

import java.time.LocalDate;
import java.time.Period;
import java.util.Optional;

@Serdeable
public record BodyProfile(Optional<Sex> sex, Optional<LocalDate> birthDate, Optional<Integer> heightCm) {

    public static BodyProfile empty() {
        return new BodyProfile(Optional.empty(), Optional.empty(), Optional.empty());
    }

    public Optional<Integer> ageOn(LocalDate date) {
        return birthDate.map(birth -> Period.between(birth, date).getYears());
    }
}
