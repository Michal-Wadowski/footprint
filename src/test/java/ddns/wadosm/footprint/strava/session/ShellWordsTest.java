package ddns.wadosm.footprint.strava.session;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShellWordsTest {

    @Test
    void splits_on_whitespace_and_line_continuations() {
        assertThat(ShellWords.split("curl 'https://a' \\\n  -H 'X: 1' \\\n  --compressed"))
                .containsExactly("curl", "https://a", "-H", "X: 1", "--compressed");
    }

    @Test
    void single_quotes_keep_everything_literally() {
        assertThat(ShellWords.split("-H 'Cookie: a=\"1\"; b=$x\\n'")).containsExactly("-H", "Cookie: a=\"1\"; b=$x\\n");
    }

    @Test
    void double_quotes_unescape_quote_backslash_and_dollar() {
        assertThat(ShellWords.split("\"a \\\"b\\\" \\$c \\\\ d\\e\"")).containsExactly("a \"b\" $c \\ d\\e");
    }

    @Test
    void ansi_c_quotes_decode_escapes() {
        assertThat(ShellWords.split("$'it\\'s \\u0105 \\x41\\n'")).containsExactly("it's ą A\n");
    }

    @Test
    void quoted_parts_join_adjacent_text_into_one_word() {
        assertThat(ShellWords.split("a'b c'\"d\"")).containsExactly("ab cd");
    }

    @Test
    void unterminated_quote_is_rejected() {
        assertThatThrownBy(() -> ShellWords.split("curl 'https://a")).isInstanceOf(InvalidRequestDumpException.class);
    }
}
