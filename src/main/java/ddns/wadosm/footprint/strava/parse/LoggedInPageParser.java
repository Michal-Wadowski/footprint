package ddns.wadosm.footprint.strava.parse;

import ddns.wadosm.footprint.FootprintProperties;
import ddns.wadosm.footprint.strava.ErrorCategory;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import ddns.wadosm.footprint.strava.StravaException;
import io.micronaut.json.tree.JsonNode;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks that a page belongs to the configured athlete's live session and takes its CSRF token. Markers confirmed on
 * every captured page (docs/research.md §4): {@code new Strava.Models.CurrentAthlete({...})} and the csrf-token meta.
 */
@Singleton
public class LoggedInPageParser {

    private static final Pattern CURRENT_ATHLETE = Pattern.compile("new Strava\\.Models\\.CurrentAthlete\\((\\{.*?\\})\\);", Pattern.DOTALL);
    private static final String CSRF_META = "meta[name=csrf-token]";
    private static final String CONTENT = "content";

    private final ObjectMapper objectMapper;
    private final long athleteId;

    public LoggedInPageParser(ObjectMapper objectMapper, FootprintProperties properties) {
        this(objectMapper, properties.athleteId());
    }

    LoggedInPageParser(ObjectMapper objectMapper, long athleteId) {
        this.objectMapper = objectMapper;
        this.athleteId = athleteId;
    }

    public LoggedInPage parse(String pageName, String html) {
        return parse(pageName, Jsoup.parse(html), html);
    }

    LoggedInPage parse(String pageName, Document document, String html) {
        JsonFields fields = new JsonFields(pageName);
        Matcher athlete = CURRENT_ATHLETE.matcher(html);
        if (!athlete.find()) {
            throw new SchemaMismatchException(pageName, "no CurrentAthlete script");
        }
        JsonNode currentAthlete = fields.parse(objectMapper, athlete.group(1));
        Optional<Boolean> loggedIn = fields.bool(currentAthlete, "currentAthlete", "logged_in");
        if (loggedIn.isPresent() && !loggedIn.get()) {
            throw new StravaException(ErrorCategory.SESSION_EXPIRED, pageName + " is shown as logged out");
        }
        Optional<Long> id = fields.integral(currentAthlete, "currentAthlete", "id");
        Optional<String> csrfToken = Optional.ofNullable(document.selectFirst(CSRF_META))
                .map(meta -> meta.attr(CONTENT))
                .filter(token -> !token.isBlank());
        if (csrfToken.isEmpty()) {
            fields.add("meta csrf-token: missing");
        }
        fields.verify();
        if (id.orElseThrow() != athleteId) {
            throw new StravaException(ErrorCategory.CHALLENGED, pageName + " is logged in as another athlete (" + id.get() + ")");
        }
        return new LoggedInPage(id.get(), csrfToken.orElseThrow());
    }
}
