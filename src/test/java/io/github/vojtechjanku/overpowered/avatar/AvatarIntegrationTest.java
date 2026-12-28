package io.github.vojtechjanku.overpowered.avatar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import javax.xml.parsers.DocumentBuilderFactory;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.StringUtils;

/**
 * The avatar as one picture: the figure's own weapon until an item bought in the
 * Agora takes their place, the items worn on top, and the outline the aura is cut to without the
 * effects.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AvatarIntegrationTest {

    private static final List<String> POSES = List.of(
            "fighter-1", "fighter-2", "fighter-3", "fighter-4", "fighter-5",
            "sorcerer-1", "sorcerer-2", "sorcerer-3", "sorcerer-4", "sorcerer-5",
            "bard-1", "bard-2", "bard-3", "bard-4", "bard-5");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AvatarArt art;

    Player player;

    @BeforeEach
    void setUp() throws Exception {
        player = new TestPlayers(mvc, jdbc).register("BARD");
    }

    @Test
    void withNothingBoughtTheFigureHoldsItsOwnWeapon() throws Exception {
        mvc.perform(get("/avatar/fighter-1.svg").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("image/svg+xml")))
                .andExpect(content().string(containsString("<g class=\"body\">")))
                .andExpect(content().string(containsString("<g class=\"own-weapon\">")));
    }

    @Test
    void aBoughtWeaponTakesThePlaceOfTheOwnOne() throws Exception {
        mvc.perform(get("/avatar/fighter-1.svg").param("wear", "broken-sword,horned-helmet").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<g class=\"broken-sword\">")))
                .andExpect(content().string(containsString("<g class=\"horned-helmet\">")))
                .andExpect(content().string(not(containsString("own-weapon"))));
    }

    @Test
    void theElementBurnsAlongTheWeaponInHand() {
        // Its own weapon, a bought one, and the bare hands of a figure without a weapon.
        assertThat(elements("fighter-1", "element-weapon")).isPositive();
        assertThat(elements("fighter-1", "element-weapon", "broken-sword")).isPositive();
        assertThat(elements("bard-2", "element-weapon")).isPositive();

        // Worn without the element, no weapon burns; and only the one in hand does.
        assertThat(elements("fighter-1", "broken-sword")).isZero();
        assertThat(art.compose("fighter-1", Set.of("element-weapon", "broken-sword"), true, false).orElseThrow())
                .isNotEqualTo(art.compose("fighter-1", Set.of("element-weapon", "ice-scythe"), true, false).orElseThrow());
    }

    /** How many layers of flame {@code pose} shows wearing {@code wear}. */
    private int elements(String pose, String... wear) {
        String svg = art.compose(pose, Set.of(wear), true, false).orElseThrow();
        return StringUtils.countOccurrencesOf(svg, "<g class=\"element-weapon\">");
    }

    @Test
    void layersArePaintedBodyFirstThenArmourThenWeapon() throws Exception {
        String svg = mvc.perform(get("/avatar/fighter-1.svg").param("wear", "dark-iron-greatsword,gold-trim-plate")
                        .session(player.session()))
                .andReturn().getResponse().getContentAsString();

        assertThat(svg).containsSubsequence("class=\"body\"", "class=\"gold-trim-plate\"", "class=\"dark-iron-greatsword\"");
        assertThat(svg).doesNotContain("class=\"own-weapon");
    }

    @Test
    void theOutlineForTheAuraIsPlainShapesWithoutTheEffects() throws Exception {
        String wear = "horned-helmet,glowing-eyes,element-weapon";
        mvc.perform(get("/avatar/sorcerer-3.svg").param("wear", wear).session(player.session()))
                .andExpect(content().string(containsString("<g class=\"horned-helmet\"><image")))
                .andExpect(content().string(containsString("<g class=\"glowing-eyes\">")))
                .andExpect(content().string(containsString("<g class=\"element-weapon\">")));
        mvc.perform(get("/avatar/sorcerer-3.svg").param("wear", wear).param("effects", "false").session(player.session()))
                .andExpect(content().string(containsString("<g class=\"horned-helmet\"><path")))
                .andExpect(content().string(not(containsString("<image"))))
                .andExpect(content().string(not(containsString("glowing-eyes"))))
                .andExpect(content().string(not(containsString("element-weapon"))));
    }

    @Test
    void anUnknownPoseIsNotFoundAndAnUnknownItemIsIgnored() throws Exception {
        mvc.perform(get("/avatar/necromancer-1.svg").session(player.session())).andExpect(status().isNotFound());
        mvc.perform(get("/avatar/bard-1.svg").param("wear", "../../etc/passwd").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<g class=\"body\">")));
    }

    @Test
    void anItemNamedTwiceIsWornOnce() throws Exception {
        mvc.perform(get("/avatar/bard-1.svg").param("wear", "horned-helmet,horned-helmet").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<g class=\"horned-helmet\">")));
    }

    @Test
    void theWideFrameHasRoomRoundTheFigure() throws Exception {
        mvc.perform(get("/avatar/bard-1.svg").session(player.session()))
                .andExpect(content().string(containsString("viewBox=\"0 0 200 300\"")));
        mvc.perform(get("/avatar/bard-1.svg").param("wide", "true").session(player.session()))
                .andExpect(content().string(containsString("viewBox=\"-12 -48 224 348\"")));
    }

    @Test
    void theClockRingIsWholeInTheWideFrameOnEveryPose() {
        Pattern ring = Pattern.compile("<g class=\"broken-clock-ring-back\"><g transform=\"translate\\((\\S+) (\\S+)\\)\">"
                + "<image x=\"(\\S+)\" y=\"(\\S+)\" width=\"(\\S+)\" height=\"(\\S+)\"");
        for (String pose : POSES) {
            Matcher found = ring.matcher(art.compose(pose, Set.of("broken-clock-ring"), true, true).orElseThrow());
            assertThat(found.find()).as(pose).isTrue();
            double[] n = IntStream.rangeClosed(1, 6).mapToDouble(i -> Double.parseDouble(found.group(i))).toArray();
            double left = n[0] + n[2];
            double top = n[1] + n[3];
            assertThat(left).as(pose + " left").isGreaterThanOrEqualTo(-12);
            assertThat(top).as(pose + " top").isGreaterThanOrEqualTo(-48);
            assertThat(left + n[4]).as(pose + " right").isLessThanOrEqualTo(212);
        }
    }

    @Test
    void aStatueIsTheFigureAndItsGearInStoneWithoutAnythingThatGlows() throws Exception {
        String wear = "horned-helmet,crimson-cloak,glowing-eyes,element-weapon,drifting-sparks";
        String statue = mvc.perform(get("/avatar/fighter-1.svg").param("wear", wear).param("stone", "true")
                        .session(player.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("image/svg+xml")))
                .andReturn().getResponse().getContentAsString();

        // What is behind the body, the body, what is in front of it: each cut out of the same rock.
        assertThat(statue).containsSubsequence("class=\"crimson-cloak-back\"", "class=\"body\"", "class=\"horned-helmet\"");
        assertThat(statue).contains("class=\"own-weapon\"", "url(#stone-rock)");
        assertThat(statue).doesNotContain("glowing-eyes", "element-weapon", "drifting-sparks");
        assertThat(art.statue("fighter-1", Set.of(), false).orElseThrow()).doesNotContain("stone-front", "stone-back");
        assertThat(art.statue("fighter-1", Set.of("broken-clock-ring"), true).orElseThrow())
                .contains("viewBox=\"-12 -48 224 348\"");
    }

    @Test
    void everyPoseHasItsOwnStatue() throws Exception {
        Set<String> statues = new HashSet<>();
        for (String pose : POSES) {
            String statue = art.statue(pose, Set.of(), false).orElseThrow();
            // Well-formed: a browser shows nothing at all of a picture with one tag left open.
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(statue.getBytes(StandardCharsets.UTF_8)));
            statues.add(statue);
        }
        assertThat(statues).hasSameSizeAs(POSES);
        mvc.perform(get("/avatar/necromancer-1.svg").param("stone", "true").session(player.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void theAvatarNeedsALogin() throws Exception {
        mvc.perform(get("/avatar/bard-1.svg")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyItemForSaleOrDroppedHasAPictureAndIsDrawnOnEveryPose() {
        List<String> items = jdbc.sql("SELECT art FROM item WHERE for_sale OR boss_code IS NOT NULL ORDER BY id")
                .query(String.class).list();

        assertThat(items).hasSize(37).doesNotContainNull().doesNotHaveDuplicates();
        for (String item : items) {
            assertThat(new ClassPathResource("static/img/items/" + item + ".webp").exists()).as(item).isTrue();
            for (String pose : POSES) {
                String svg = art.compose(pose, Set.of(item), true, false).orElseThrow();
                assertThat(svg).as(item + " on " + pose).contains("<g class=\"" + item);
            }
        }
    }
}
