package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.activity.ExportedActivity;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import jakarta.inject.Singleton;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads activities.csv of a Polish-language export (docs/research.md §8). Header names repeat (display value, then
 * raw number), so columns are taken by position, and the header is checked first: an export in another language or
 * layout is refused instead of being misread.
 */
@Singleton
public class ExportCsvParser {

    static final String FILE = "activities.csv";
    static final int ID = 0;
    static final int START = 1;
    static final int NAME = 2;
    static final int TYPE = 3;
    static final int DESCRIPTION = 4;
    static final int COMMUTE = 9;
    static final int FILE_NAME = 12;
    static final int ELAPSED_SECONDS = 15;
    static final int MOVING_SECONDS = 16;
    static final int DISTANCE_METERS = 17;
    static final int ELEVATION_GAIN = 20;
    static final int MAX_HEART_RATE = 30;
    static final int AVERAGE_HEART_RATE = 31;

    /**
     * Column index → header expected there. Only columns that are read are checked.
     */
    static final Map<Integer, String> EXPECTED_HEADER = Map.ofEntries(
            Map.entry(ID, "Identyfikator aktywności"),
            Map.entry(START, "Data aktywności"),
            Map.entry(NAME, "Nazwa aktywności"),
            Map.entry(TYPE, "Rodzaj aktywności"),
            Map.entry(DESCRIPTION, "Opis aktywności"),
            Map.entry(COMMUTE, "Aktywność w ramach dojazdu"),
            Map.entry(FILE_NAME, "Nazwa pliku"),
            Map.entry(ELAPSED_SECONDS, "Czas całkowity"),
            Map.entry(MOVING_SECONDS, "Czas ruchu"),
            Map.entry(DISTANCE_METERS, "Dystans"),
            Map.entry(ELEVATION_GAIN, "Suma przewyższeń"),
            Map.entry(MAX_HEART_RATE, "Maksymalne tętno"),
            Map.entry(AVERAGE_HEART_RATE, "Średnie tętno"));

    /**
     * Activity types as the Polish export names them → Strava sport types. Only names seen in a real export are
     * listed; extend when an import reports an unknown one.
     */
    static final Map<String, String> SPORT_TYPES = Map.of(
            "Spacer", "Walk",
            "Bieganie", "Run",
            "Jazda", "Ride",
            "Wędrówka", "Hike",
            "Kanadyjka", "Canoeing");

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("sty", 1), Map.entry("lut", 2), Map.entry("mar", 3), Map.entry("kwi", 4), Map.entry("maj", 5), Map.entry("cze", 6),
            Map.entry("lip", 7), Map.entry("sie", 8), Map.entry("wrz", 9), Map.entry("paź", 10), Map.entry("lis", 11), Map.entry("gru", 12));
    // "16 paź 2026, 15:25:20", in UTC
    private static final Pattern START_TIME = Pattern.compile("(\\d{1,2}) (\\p{L}+) (\\d{4}), (\\d{1,2}):(\\d{2}):(\\d{2})");
    private static final String TRUE = "true";
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    public List<ExportedActivity> parse(String csv) {
        return parseRows(csv).stream().map(ParsedRow::activity).toList();
    }

    /**
     * Also returns each row on its own with the header (a two-line CSV), kept as the raw payload of the activity.
     */
    public List<ParsedRow> parseRows(String csv) {
        List<List<String>> rows = Csv.parse(csv.startsWith(BYTE_ORDER_MARK) ? csv.substring(1) : csv);
        if (rows.isEmpty()) {
            throw new SchemaMismatchException(FILE, "empty file");
        }
        List<String> header = rows.getFirst();
        List<String> mismatches = new ArrayList<>();
        EXPECTED_HEADER.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(column -> {
            String actual = column.getKey() < header.size() ? header.get(column.getKey()) : "<none>";
            if (!column.getValue().equals(actual)) {
                mismatches.add("column " + column.getKey() + ": expected '" + column.getValue() + "', found '" + actual + "'");
            }
        });
        if (!mismatches.isEmpty()) {
            throw new SchemaMismatchException(FILE, mismatches);
        }
        List<ParsedRow> activities = new ArrayList<>();
        String headerLine = Csv.format(header);
        for (int index = 1; index < rows.size(); index++) {
            List<String> row = rows.get(index);
            row(row, "row " + index, header.size(), mismatches)
                    .ifPresent(activity -> activities.add(new ParsedRow(activity, headerLine + "\n" + Csv.format(row) + "\n")));
        }
        if (!mismatches.isEmpty()) {
            throw new SchemaMismatchException(FILE, mismatches);
        }
        return activities;
    }

    private static Optional<ExportedActivity> row(List<String> row, String where, int columns, List<String> mismatches) {
        if (row.size() != columns) {
            mismatches.add(where + ": " + row.size() + " columns instead of " + columns);
            return Optional.empty();
        }
        int before = mismatches.size();
        Optional<Long> id = value(row, ID, where, mismatches, Long::parseLong);
        Optional<Instant> start = startTime(row.get(START), where, mismatches);
        Optional<String> sportType = Optional.ofNullable(SPORT_TYPES.get(row.get(TYPE)));
        if (sportType.isEmpty()) {
            mismatches.add(where + ": unknown activity type '" + row.get(TYPE) + "' (add it to ExportCsvParser.SPORT_TYPES)");
        }
        Optional<Integer> elapsed = value(row, ELAPSED_SECONDS, where, mismatches, ExportCsvParser::seconds);
        Optional<Integer> moving = value(row, MOVING_SECONDS, where, mismatches, ExportCsvParser::seconds);
        Optional<Double> distance = value(row, DISTANCE_METERS, where, mismatches, Double::parseDouble);
        Optional<Double> elevationGain = optional(row, ELEVATION_GAIN, where, mismatches, Double::parseDouble);
        Optional<Integer> maxHeartRate = optional(row, MAX_HEART_RATE, where, mismatches, ExportCsvParser::seconds);
        Optional<Integer> averageHeartRate = optional(row, AVERAGE_HEART_RATE, where, mismatches, ExportCsvParser::seconds);
        if (row.get(FILE_NAME).isBlank()) {
            mismatches.add(where + ": no file name");
        }
        if (mismatches.size() > before) {
            return Optional.empty();
        }
        return Optional.of(new ExportedActivity(id.orElseThrow(), start.orElseThrow(), row.get(NAME), sportType.orElseThrow(),
                row.get(DESCRIPTION), row.get(FILE_NAME), elapsed.orElseThrow(), moving.orElseThrow(), distance.orElseThrow(),
                elevationGain, TRUE.equals(row.get(COMMUTE)), averageHeartRate, maxHeartRate));
    }

    private static Optional<Instant> startTime(String text, String where, List<String> mismatches) {
        Matcher matcher = START_TIME.matcher(text);
        Optional<Integer> month = matcher.matches() ? Optional.ofNullable(MONTHS.get(matcher.group(2))) : Optional.empty();
        if (month.isEmpty()) {
            mismatches.add(where + ": unexpected date '" + text + "'");
            return Optional.empty();
        }
        LocalDate date = LocalDate.of(Integer.parseInt(matcher.group(3)), month.get(), Integer.parseInt(matcher.group(1)));
        LocalTime time = LocalTime.of(Integer.parseInt(matcher.group(4)), Integer.parseInt(matcher.group(5)), Integer.parseInt(matcher.group(6)));
        return Optional.of(LocalDateTime.of(date, time).toInstant(ZoneOffset.UTC));
    }

    // Raw columns hold numbers like "3761.0"
    private static int seconds(String value) {
        return (int) Math.round(Double.parseDouble(value));
    }

    private static <T> Optional<T> value(List<String> row, int column, String where, List<String> mismatches, Function<String, T> parse) {
        Optional<T> value = optional(row, column, where, mismatches, parse);
        if (value.isEmpty() && row.get(column).isBlank()) {
            mismatches.add(where + ": column " + column + " is empty");
        }
        return value;
    }

    private static <T> Optional<T> optional(List<String> row, int column, String where, List<String> mismatches, Function<String, T> parse) {
        String text = row.get(column).strip();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(parse.apply(text));
        } catch (RuntimeException e) {
            mismatches.add(where + ": column " + column + " is not a number: '" + text + "'");
            return Optional.empty();
        }
    }

    public record ParsedRow(ExportedActivity activity, String csv) {
    }
}
