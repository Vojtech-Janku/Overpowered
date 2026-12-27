package io.github.vojtechjanku.overpowered;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Rules for the stylesheet that no page test would notice being broken. */
class StylesheetTest {

    /**
     * A backdrop blur gives every panel a drawing surface of its own, blurred again on each frame of
     * the avatar's animation. A browser that fell behind showed the stats as an empty dark box that
     * filled in piece by piece.
     */
    @Test
    void nothingBlursWhatIsBehindIt() throws IOException {
        String css = new ClassPathResource("static/css/app.css").getContentAsString(StandardCharsets.UTF_8);

        assertThat(css).doesNotContainPattern("backdrop-filter\\s*:");
    }
}
