package ddns.wadosm.footprint.strava.session;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Splits a POSIX shell command line into words the way bash does for the quoting browsers use in "Copy as cURL":
 * single quotes, double quotes, ANSI-C {@code $'...'} (Chrome), backslash escapes and line continuations.
 */
final class ShellWords {

    private static final char SINGLE_QUOTE = '\'';
    private static final char DOUBLE_QUOTE = '"';
    private static final char BACKSLASH = '\\';
    private static final char DOLLAR = '$';
    private static final char NEWLINE = '\n';
    private static final String DOUBLE_QUOTE_ESCAPABLE = "\"\\$`\n";
    private static final int HEX_BYTE_DIGITS = 2;
    private static final int UNICODE_DIGITS = 4;
    private static final int HEX_RADIX = 16;

    private final String input;
    private int position;

    private ShellWords(String input) {
        this.input = input;
    }

    static List<String> split(String commandLine) {
        return new ShellWords(commandLine.replace("\r\n", "\n")).words();
    }

    private List<String> words() {
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        boolean inWord = false;
        while (position < input.length()) {
            char current = input.charAt(position);
            if (Character.isWhitespace(current)) {
                if (inWord) {
                    words.add(word.toString());
                    word.setLength(0);
                    inWord = false;
                }
                position++;
                continue;
            }
            inWord = true;
            if (current == SINGLE_QUOTE) {
                word.append(singleQuoted());
            } else if (current == DOLLAR && peek(1) == SINGLE_QUOTE) {
                position++;
                word.append(ansiCQuoted());
            } else if (current == DOUBLE_QUOTE) {
                word.append(doubleQuoted());
            } else if (current == BACKSLASH) {
                position++;
                if (position < input.length() && input.charAt(position) != NEWLINE) {
                    word.append(input.charAt(position));
                } else if (word.isEmpty()) {
                    inWord = false;
                }
                position++;
            } else {
                word.append(current);
                position++;
            }
        }
        if (inWord) {
            words.add(word.toString());
        }
        return words;
    }

    private String singleQuoted() {
        int end = closing(SINGLE_QUOTE, position + 1);
        String content = input.substring(position + 1, end);
        position = end + 1;
        return content;
    }

    private String doubleQuoted() {
        StringBuilder content = new StringBuilder();
        position++;
        while (position < input.length() && input.charAt(position) != DOUBLE_QUOTE) {
            char current = input.charAt(position);
            if (current == BACKSLASH && DOUBLE_QUOTE_ESCAPABLE.indexOf(peek(1)) >= 0) {
                if (peek(1) != NEWLINE) {
                    content.append(peek(1));
                }
                position += 2;
            } else {
                content.append(current);
                position++;
            }
        }
        requireClosed(DOUBLE_QUOTE);
        position++;
        return content.toString();
    }

    private String ansiCQuoted() {
        StringBuilder content = new StringBuilder();
        position++;
        while (position < input.length() && input.charAt(position) != SINGLE_QUOTE) {
            char current = input.charAt(position);
            if (current != BACKSLASH) {
                content.append(current);
                position++;
                continue;
            }
            char escaped = peek(1);
            position += 2;
            switch (escaped) {
                case 'n' -> content.append('\n');
                case 't' -> content.append('\t');
                case 'r' -> content.append('\r');
                case 'x' -> content.append((char) hex(HEX_BYTE_DIGITS));
                case 'u' -> content.append((char) hex(UNICODE_DIGITS));
                default -> content.append(escaped);
            }
        }
        requireClosed(SINGLE_QUOTE);
        position++;
        return content.toString();
    }

    private int hex(int digits) {
        int end = Math.min(position + digits, input.length());
        String hexDigits = input.substring(position, end);
        position = end;
        return HexFormat.isHexDigit(hexDigits.isEmpty() ? 'x' : hexDigits.charAt(0)) ? Integer.parseInt(hexDigits, HEX_RADIX) : 0;
    }

    private int closing(char quote, int from) {
        int end = input.indexOf(quote, from);
        if (end < 0) {
            throw new InvalidRequestDumpException("Unterminated " + quote + " quote");
        }
        return end;
    }

    private void requireClosed(char quote) {
        if (position >= input.length()) {
            throw new InvalidRequestDumpException("Unterminated " + quote + " quote");
        }
    }

    private char peek(int offset) {
        int index = position + offset;
        return index < input.length() ? input.charAt(index) : 0;
    }
}
