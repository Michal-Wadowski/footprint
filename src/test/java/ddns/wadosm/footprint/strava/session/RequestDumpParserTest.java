package ddns.wadosm.footprint.strava.session;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestDumpParserTest {

    private static final String USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64; rv:146.0) Gecko/20100101 Firefox/146.0";
    // Shape of Firefox 146 "Copy as cURL (POSIX)", values made up
    private static final String FIREFOX_CURL = """
            curl 'https://www.strava.com/athlete/training_activities?keywords=&page=2&per_page=20' \\
              --compressed \\
              -H 'User-Agent: %s' \\
              -H 'Accept: text/javascript, application/javascript, application/ecmascript, application/x-ecmascript' \\
              -H 'Accept-Language: en-US,en;q=0.7,pl;q=0.3' \\
              -H 'X-CSRF-Token: csrf-token-value-1234' \\
              -H 'X-Requested-With: XMLHttpRequest' \\
              -H 'Connection: keep-alive' \\
              -H 'Referer: https://www.strava.com/athlete/training' \\
              -H 'Cookie: CookieConsent={stamp:%%27abc%%27}; sp=0b6a7e1f-aaaa; _strava4_session=sessionvalue1234567890; _ga=GA1.1.1' \\
              -H 'Sec-Fetch-Dest: empty'
            """.formatted(USER_AGENT);

    private final RequestDumpParser parser = new RequestDumpParser();

    @Test
    void reads_cookies_user_agent_and_language_from_firefox_curl() {
        PastedRequest pasted = parser.parse(FIREFOX_CURL);

        assertThat(pasted.cookies().names()).containsExactly("CookieConsent", "sp", "_strava4_session", "_ga");
        assertThat(pasted.cookies().values()).containsEntry("_strava4_session", "sessionvalue1234567890")
                .containsEntry("CookieConsent", "{stamp:%27abc%27}");
        assertThat(pasted.userAgent()).isEqualTo(USER_AGENT);
        assertThat(pasted.acceptLanguage()).isEqualTo("en-US,en;q=0.7,pl;q=0.3");
    }

    @Test
    void reads_chrome_curl_with_cookie_option_and_ansi_c_quotes() {
        String chrome = "curl $'https://www.strava.com/athlete/training' -b $'_strava4_session=abcdefghij12; a=b' "
                + "-H 'user-agent: Chrome/140' -H 'accept-language: pl-PL,pl;q=0.9'";

        PastedRequest pasted = parser.parse(chrome);

        assertThat(pasted.cookies().values()).containsEntry("_strava4_session", "abcdefghij12").containsEntry("a", "b");
        assertThat(pasted.userAgent()).isEqualTo("Chrome/140");
        assertThat(pasted.acceptLanguage()).isEqualTo("pl-PL,pl;q=0.9");
    }

    @Test
    void reads_raw_request_headers() {
        String raw = """
                GET /athlete/training HTTP/2
                Host: www.strava.com
                User-Agent: %s
                Accept-Language: en-US,en;q=0.7,pl;q=0.3
                Cookie: sp=1; _strava4_session=sessionvalue1234567890
                """.formatted(USER_AGENT);

        PastedRequest pasted = parser.parse(raw);

        assertThat(pasted.cookies().names()).containsExactly("sp", "_strava4_session");
        assertThat(pasted.userAgent()).isEqualTo(USER_AGENT);
    }

    @Test
    void missing_session_cookie_is_reported_by_name_without_values() {
        assertThatThrownBy(() -> parser.parse("curl 'https://www.strava.com/' -H 'User-Agent: x' -H 'Cookie: sp=secretvalue123'"))
                .isInstanceOf(InvalidRequestDumpException.class)
                .hasMessageContaining("_strava4_session is missing")
                .hasMessageContaining("sp")
                .hasMessageNotContaining("secretvalue123");
    }

    @Test
    void request_for_another_site_is_rejected() {
        assertThatThrownBy(() -> parser.parse("curl 'https://evil.example/strava.com' -H 'User-Agent: x' -H 'Cookie: _strava4_session=abcdefghij'"))
                .isInstanceOf(InvalidRequestDumpException.class)
                .hasMessageContaining("evil.example");
    }

    @Test
    void user_agent_is_required() {
        assertThatThrownBy(() -> parser.parse("curl 'https://www.strava.com/' -H 'Cookie: _strava4_session=abcdefghij'"))
                .isInstanceOf(InvalidRequestDumpException.class)
                .hasMessageContaining("User-Agent");
    }

    @Test
    void empty_paste_is_rejected() {
        assertThatThrownBy(() -> parser.parse("  ")).isInstanceOf(InvalidRequestDumpException.class);
    }

    @Test
    void to_string_never_shows_cookie_values() {
        assertThat(parser.parse(FIREFOX_CURL).toString()).doesNotContain("sessionvalue1234567890");
    }
}
