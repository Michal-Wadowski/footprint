package ddns.wadosm.footprint.store;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * @param text  every word must appear in the name or description (case and diacritics ignored)
 * @param from  local date of the start, inclusive
 * @param to    inclusive
 */
public record ActivityQuery(String text, Set<String> sportTypes, Optional<LocalDate> from, Optional<LocalDate> to,
                            ActivitySort sort, int offset, int limit) {
}
