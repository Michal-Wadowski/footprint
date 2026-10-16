package ddns.wadosm.footprint.store;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchTextTest {

    @Test
    void ignores_case_and_polish_diacritics() {
        assertThat(SearchText.normalize("Łąka ŻÓŁW Wędrówka")).isEqualTo("laka zolw wedrowka");
    }

    @Test
    void splits_query_into_normalised_words() {
        assertThat(SearchText.words("  Popołudniowy   BIEG ")).containsExactly("popoludniowy", "bieg");
        assertThat(SearchText.words("")).isEmpty();
    }
}
