package ddns.wadosm.footprint.strava.session;

import jakarta.inject.Singleton;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads cookies and browser headers from what the Session page receives: a "Copy as cURL (POSIX)" command or raw
 * request headers ("Copy Request Headers": a request line followed by {@code Name: value} lines).
 */
@Singleton
public class RequestDumpParser {

    static final String SESSION_COOKIE = "_strava4_session";
    private static final String STRAVA_HOST_SUFFIX = "strava.com";
    private static final String CURL = "curl";
    private static final String HEADER_SEPARATOR = ":";
    private static final String COOKIE = "cookie";
    private static final String USER_AGENT = "user-agent";
    private static final String ACCEPT_LANGUAGE = "accept-language";
    private static final String DEFAULT_ACCEPT_LANGUAGE = "en-US,en;q=0.5";
    private static final Set<String> HEADER_OPTIONS = Set.of("-H", "--header");
    private static final Set<String> COOKIE_OPTIONS = Set.of("-b", "--cookie");
    private static final Set<String> USER_AGENT_OPTIONS = Set.of("-A", "--user-agent");
    private static final String URL_OPTION = "--url";
    // Options of "Copy as cURL" that take a value which must not be mistaken for the URL
    private static final Set<String> OTHER_VALUE_OPTIONS = Set.of("-X", "--request", "-d", "--data", "--data-raw",
            "--data-binary", "--data-urlencode", "-e", "--referer", "-o", "--output", "-u", "--user", "-F", "--form");
    private static final String OPTION_PREFIX = "-";

    public PastedRequest parse(String dump) {
        String trimmed = Optional.ofNullable(dump).map(String::strip).orElse("");
        if (trimmed.isEmpty()) {
            throw new InvalidRequestDumpException("Nothing pasted");
        }
        Request request = trimmed.regionMatches(true, 0, CURL, 0, CURL.length()) ? fromCurl(trimmed) : fromRawHeaders(trimmed);
        return validated(request);
    }

    private static Request fromCurl(String command) {
        List<String> words = ShellWords.split(command);
        Map<String, String> headers = new LinkedHashMap<>();
        List<String> cookieValues = new ArrayList<>();
        List<String> urls = new ArrayList<>();
        for (int index = 1; index < words.size(); index++) {
            String word = words.get(index);
            Optional<String> value = index + 1 < words.size() ? Optional.of(words.get(index + 1)) : Optional.empty();
            if (HEADER_OPTIONS.contains(word)) {
                value.ifPresent(header -> putHeader(headers, header));
            } else if (COOKIE_OPTIONS.contains(word)) {
                value.ifPresent(cookieValues::add);
            } else if (USER_AGENT_OPTIONS.contains(word)) {
                value.ifPresent(userAgent -> headers.put(USER_AGENT, userAgent));
            } else if (URL_OPTION.equals(word)) {
                value.ifPresent(urls::add);
            } else if (!OTHER_VALUE_OPTIONS.contains(word)) {
                if (!word.startsWith(OPTION_PREFIX)) {
                    urls.add(word);
                }
                continue;
            }
            index++;
        }
        Optional.ofNullable(headers.get(COOKIE)).ifPresent(cookieValues::addFirst);
        return new Request(headers, cookieValues, urls.stream().findFirst());
    }

    // Request line first (e.g. "GET /athlete/training HTTP/2"), then headers; a Host header gives the address
    private static Request fromRawHeaders(String dump) {
        Map<String, String> headers = new LinkedHashMap<>();
        dump.lines().skip(1).forEach(line -> putHeader(headers, line));
        List<String> cookieValues = Optional.ofNullable(headers.get(COOKIE)).map(List::of).orElseGet(List::of);
        Optional<String> url = Optional.ofNullable(headers.get("host")).map(host -> "https://" + host + "/");
        return new Request(headers, cookieValues, url);
    }

    private static void putHeader(Map<String, String> headers, String line) {
        int separator = line.indexOf(HEADER_SEPARATOR);
        if (separator > 0) {
            headers.put(line.substring(0, separator).strip().toLowerCase(Locale.ROOT), line.substring(separator + 1).strip());
        }
    }

    private static PastedRequest validated(Request request) {
        request.url().ifPresent(RequestDumpParser::requireStrava);
        Cookies cookies = request.cookieValues().stream()
                .map(Cookies::fromHeader)
                .reduce(Cookies.empty(), RequestDumpParser::merge);
        if (!cookies.contains(SESSION_COOKIE)) {
            throw new InvalidRequestDumpException(cookies.names().isEmpty()
                    ? "No cookies found - copy a request made while logged in to strava.com"
                    : "Cookie " + SESSION_COOKIE + " is missing (found: " + String.join(", ", cookies.names()) + ")");
        }
        String userAgent = Optional.ofNullable(request.headers().get(USER_AGENT))
                .filter(value -> !value.isBlank())
                .orElseThrow(() -> new InvalidRequestDumpException("No User-Agent header found"));
        String acceptLanguage = Optional.ofNullable(request.headers().get(ACCEPT_LANGUAGE)).orElse(DEFAULT_ACCEPT_LANGUAGE);
        return new PastedRequest(cookies, userAgent, acceptLanguage);
    }

    private static void requireStrava(String url) {
        String host = Optional.ofNullable(URI.create(url.strip()).getHost()).orElse("");
        if (!host.equals(STRAVA_HOST_SUFFIX) && !host.endsWith("." + STRAVA_HOST_SUFFIX)) {
            throw new InvalidRequestDumpException("The request is not for strava.com but for " + host);
        }
    }

    private static Cookies merge(Cookies first, Cookies second) {
        Map<String, String> merged = new LinkedHashMap<>(first.values());
        merged.putAll(second.values());
        return new Cookies(merged);
    }

    private record Request(Map<String, String> headers, List<String> cookieValues, Optional<String> url) {

        @Override
        public String toString() {
            return "Request" + headers.keySet();
        }
    }
}
