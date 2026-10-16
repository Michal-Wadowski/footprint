package ddns.wadosm.footprint.strava.session;

import jakarta.inject.Singleton;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Removes secrets from text that leaves the HTTP layer: error messages, stored raw responses, notifications.
 * Known values (current cookies, CSRF tokens seen in this run) are replaced wherever they appear; patterns catch
 * secrets in known places even when their value is not known (e.g. a fresh anonymous session cookie).
 */
@Singleton
public class Redactor {

    public static final String REDACTED = "<redacted>";
    // Shorter cookie values (e.g. consent flags) are no secret and would match unrelated text
    private static final int MIN_SECRET_LENGTH = 8;
    private static final List<Replacement> PATTERNS = List.of(
            new Replacement(Pattern.compile("(?i)(?<![-\\w])(cookie:\\s*)[^\\r\\n'\"]+"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(?i)(set-cookie:\\s*[^=\\s]+=)[^;\\r\\n]*"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(_strava4_session=)[^;\\s'\"]+"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(?i)(x-csrf-token:\\s*)[^\\s'\"]+"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(name=\"csrf-token\" content=\")[^\"]*"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(formAuthenticityToken\\s*=\\s*')[^']*"), "$1" + REDACTED),
            new Replacement(Pattern.compile("(name=\"authenticity_token\"[^>]*value=\")[^\"]*"), "$1" + REDACTED),
            new Replacement(Pattern.compile("xox[a-z]-[A-Za-z0-9-]+"), REDACTED));

    private final SessionStore sessionStore;
    private final Set<String> tokens = ConcurrentHashMap.newKeySet();

    public Redactor(SessionStore sessionStore) {
        this.sessionStore = sessionStore;
    }

    /**
     * Remembers a secret seen at run time (e.g. a CSRF token) so it is removed from later text too.
     */
    public void remember(String secret) {
        Optional.ofNullable(secret).filter(value -> value.length() >= MIN_SECRET_LENGTH).ifPresent(tokens::add);
    }

    public String redact(String text) {
        return redact(text, Stream.concat(tokens.stream(), sessionValues()).toList());
    }

    /**
     * Also removes the cookies of a session not stored yet (e.g. one updated during a run).
     */
    public String redact(String text, StravaSession session) {
        return redact(redact(text), session.cookies().values().values());
    }

    public static String redact(String text, Collection<String> secrets) {
        if (text == null) {
            return null;
        }
        String result = text;
        for (String secret : secrets) {
            if (secret.length() >= MIN_SECRET_LENGTH) {
                result = result.replace(secret, REDACTED);
            }
        }
        for (Replacement replacement : PATTERNS) {
            result = replacement.pattern().matcher(result).replaceAll(replacement.replacement());
        }
        return result;
    }

    private Stream<String> sessionValues() {
        return sessionStore.load().stream().flatMap(session -> session.cookies().values().values().stream());
    }

    private record Replacement(Pattern pattern, String replacement) {
    }
}
