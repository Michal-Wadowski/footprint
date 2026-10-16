package ddns.wadosm.footprint.strava.http;

import ddns.wadosm.footprint.strava.session.StravaSession;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;

/**
 * Requests with the headers Firefox sent in the captured session (docs/research.md §2, §3). User-Agent and
 * Accept-Language come from the pasted request, so they always match the browser the cookies belong to.
 */
final class StravaRequests {

    static final String ORIGIN = "https://www.strava.com";
    private static final String ACCEPT_HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    // What Strava's jQuery-based pages send for their JSON calls
    private static final String ACCEPT_XHR = "text/javascript, application/javascript, application/ecmascript, application/x-ecmascript";
    // The browser also offers br and zstd; the client decompresses gzip and deflate only
    private static final String ACCEPT_ENCODING = "gzip, deflate";

    private StravaRequests() {
    }

    static MutableHttpRequest<?> page(String pathAndQuery, String referer, StravaSession session) {
        return browser(HttpRequest.GET(pathAndQuery), session)
                .header(HttpHeaders.ACCEPT, ACCEPT_HTML)
                .header(HttpHeaders.REFERER, referer)
                .header("Upgrade-Insecure-Requests", "1")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "same-origin")
                .header("Sec-Fetch-User", "?1")
                .header("Priority", "u=0, i");
    }

    static MutableHttpRequest<?> xhr(String pathAndQuery, String referer, String csrfToken, StravaSession session) {
        return browser(HttpRequest.GET(pathAndQuery), session)
                .header(HttpHeaders.ACCEPT, ACCEPT_XHR)
                .header(HttpHeaders.REFERER, referer)
                .header("X-CSRF-Token", csrfToken)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Site", "same-origin");
    }

    private static MutableHttpRequest<?> browser(MutableHttpRequest<?> request, StravaSession session) {
        request.header(HttpHeaders.USER_AGENT, session.userAgent())
                .header(HttpHeaders.ACCEPT_LANGUAGE, session.acceptLanguage())
                .header(HttpHeaders.ACCEPT_ENCODING, ACCEPT_ENCODING);
        session.cookies().header().ifPresent(cookies -> request.header(HttpHeaders.COOKIE, cookies));
        return request;
    }
}
