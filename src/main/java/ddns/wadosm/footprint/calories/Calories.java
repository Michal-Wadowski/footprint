package ddns.wadosm.footprint.calories;

import io.micronaut.serde.annotation.Serdeable;

import java.util.Optional;

/**
 * @param explanation the inputs used, shown next to the value so it can be checked
 */
@Serdeable
public record Calories(Optional<Double> kcal, CalorieMethod method, String explanation) {

    public static Calories none(String reason) {
        return new Calories(Optional.empty(), CalorieMethod.NONE, reason);
    }
}
