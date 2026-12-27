package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** The settings page offers time zones from a list of its own (js/zones.js). */
class TimeZoneListTest {

    @Test
    void theServerKnowsEveryTimeZoneThePageOffers() throws IOException {
        String js = new ClassPathResource("static/js/zones.js").getContentAsString(StandardCharsets.UTF_8);
        String table = js.substring(js.indexOf("`") + 1, js.lastIndexOf("`"));

        assertThat(Pattern.compile("\\w+/\\S+").matcher(table).results().map(m -> m.group()))
                .hasSizeGreaterThan(400)
                .doesNotHaveDuplicates()
                .allSatisfy(zone -> assertThat(ZoneId.getAvailableZoneIds()).contains(zone));
    }
}
