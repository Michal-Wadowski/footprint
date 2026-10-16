package ddns.wadosm.footprint.export;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * RFC 4180 CSV as written by Strava's export: comma separated, double quotes around values with commas, quotes or
 * line breaks (descriptions span lines), doubled quotes inside.
 */
final class Csv {

    private static final char QUOTE = '"';
    private static final char SEPARATOR = ',';
    private static final char CARRIAGE_RETURN = '\r';
    private static final char NEWLINE = '\n';

    private Csv() {
    }

    static String format(List<String> row) {
        return row.stream()
                .map(value -> value.indexOf(SEPARATOR) >= 0 || value.indexOf(QUOTE) >= 0 || value.indexOf(NEWLINE) >= 0
                        ? QUOTE + value.replace(String.valueOf(QUOTE), String.valueOf(QUOTE) + QUOTE) + QUOTE
                        : value)
                .collect(Collectors.joining(String.valueOf(SEPARATOR)));
    }

    static List<List<String>> parse(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        boolean rowStarted = false;
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if (quoted) {
                if (current == QUOTE && index + 1 < text.length() && text.charAt(index + 1) == QUOTE) {
                    value.append(QUOTE);
                    index++;
                } else if (current == QUOTE) {
                    quoted = false;
                } else {
                    value.append(current);
                }
                continue;
            }
            switch (current) {
                case QUOTE -> {
                    quoted = true;
                    rowStarted = true;
                }
                case SEPARATOR -> {
                    row.add(value.toString());
                    value.setLength(0);
                    rowStarted = true;
                }
                case CARRIAGE_RETURN -> {
                }
                case NEWLINE -> {
                    if (rowStarted || !value.isEmpty()) {
                        row.add(value.toString());
                        rows.add(row);
                    }
                    row = new ArrayList<>();
                    value.setLength(0);
                    rowStarted = false;
                }
                default -> {
                    value.append(current);
                    rowStarted = true;
                }
            }
        }
        if (rowStarted || !value.isEmpty()) {
            row.add(value.toString());
            rows.add(row);
        }
        return rows;
    }
}
