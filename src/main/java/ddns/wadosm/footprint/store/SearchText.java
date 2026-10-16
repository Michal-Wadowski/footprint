package ddns.wadosm.footprint.store;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Text normalised for searching: lower case, without diacritics, so "laka" finds "Łąka".
 */
public final class SearchText {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private SearchText() {
    }

    public static String normalize(String text) {
        String decomposed = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        // ł has no decomposition
        return COMBINING_MARKS.matcher(decomposed).replaceAll("").replace('ł', 'l');
    }

    public static List<String> words(String query) {
        return Arrays.stream(WHITESPACE.split(normalize(query).strip())).filter(word -> !word.isEmpty()).toList();
    }
}
