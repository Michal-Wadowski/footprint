package ddns.wadosm.footprint.strava.session;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CookiesTest {

    @Test
    void set_cookie_updates_keep_order_and_last_value_wins() {
        Cookies cookies = Cookies.fromHeader("a=1; b=2");

        Cookies updated = cookies.with(List.of("b=3; Path=/; HttpOnly", "c=4; Secure", "b=5"));

        assertThat(updated.header()).contains("a=1; b=5; c=4");
    }

    @Test
    void values_may_contain_equals_signs() {
        assertThat(Cookies.fromHeader("token=abc==; x=1").values()).containsEntry("token", "abc==");
    }

    @Test
    void to_string_shows_names_only() {
        assertThat(Cookies.fromHeader("secret=verysecretvalue").toString()).isEqualTo("Cookies[secret]");
    }
}
