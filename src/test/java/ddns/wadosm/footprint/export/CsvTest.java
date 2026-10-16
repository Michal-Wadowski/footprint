package ddns.wadosm.footprint.export;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvTest {

    @Test
    void quoted_values_keep_commas_quotes_and_line_breaks() {
        String csv = "a,\"b, c\",\"say \"\"hi\"\"\"\r\n\"multi\nline\",,x\n";

        assertThat(Csv.parse(csv)).containsExactly(List.of("a", "b, c", "say \"hi\""), List.of("multi\nline", "", "x"));
    }

    @Test
    void formatting_round_trips() {
        List<String> row = List.of("plain", "with, comma", "with \"quote\"", "multi\nline", "");

        assertThat(Csv.parse(Csv.format(row) + "\n")).containsExactly(row);
    }
}
