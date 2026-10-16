package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.strava.SchemaMismatchException;
import io.micronaut.json.tree.JsonNode;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads only what every activity page layout has in common; the stats object differs per type (Run/Walk vs Ride,
 * docs/research.md §3) and is not used.
 */
@Singleton
@RequiredArgsConstructor
public class ActivityPageParser {

    private static final Pattern PAGE_VIEW = Pattern.compile("Strava\\.Labs\\.Activities\\.Pages\\.\\w+PageView\\((\\d+),\\s*'([^']+)'");
    private static final Pattern HAS_STREAMS = Pattern.compile("\\.hasStreams\\((true|false)\\)");
    private static final Pattern PRIVACY_ZONES = Pattern.compile("var privacyZones = (\\[.*?\\]);", Pattern.DOTALL);

    private final LoggedInPageParser loggedInPageParser;
    private final ObjectMapper objectMapper;

    public ActivityPage parse(long expectedId, String html) {
        String pageName = "activity page " + expectedId;
        LoggedInPage loggedIn = loggedInPageParser.parse(pageName, Jsoup.parse(html), html);
        List<String> mismatches = new ArrayList<>();
        Optional<Matcher> pageView = find(PAGE_VIEW, html);
        if (pageView.isEmpty()) {
            mismatches.add("no PageView(id, type) script");
        } else if (Long.parseLong(pageView.get().group(1)) != expectedId) {
            mismatches.add("PageView is for activity " + pageView.get().group(1));
        }
        Optional<Boolean> hasStreams = find(HAS_STREAMS, html).map(matcher -> Boolean.parseBoolean(matcher.group(1)));
        if (hasStreams.isEmpty()) {
            mismatches.add("no hasStreams(...) call");
        }
        Optional<Integer> privacyZones = find(PRIVACY_ZONES, html).flatMap(matcher -> arraySize(matcher.group(1)));
        if (privacyZones.isEmpty()) {
            mismatches.add("no readable privacyZones array");
        }
        if (!mismatches.isEmpty()) {
            throw new SchemaMismatchException(pageName, mismatches);
        }
        return new ActivityPage(loggedIn, expectedId, pageView.orElseThrow().group(2), hasStreams.orElseThrow(), privacyZones.orElseThrow());
    }

    private Optional<Integer> arraySize(String json) {
        try {
            return Optional.ofNullable(objectMapper.readValue(json, JsonNode.class)).filter(JsonNode::isArray).map(JsonNode::size);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static Optional<Matcher> find(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? Optional.of(matcher) : Optional.empty();
    }
}
