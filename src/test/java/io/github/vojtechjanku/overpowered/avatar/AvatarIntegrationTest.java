package io.github.vojtechjanku.overpowered.avatar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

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
    void aBareHandedFigureTakesTheElementInItsHands() throws Exception {
        mvc.perform(get("/avatar/bard-2.svg").session(player.session()))
                .andExpect(content().string(containsString("<g class=\"body\">")))
                .andExpect(content().string(not(containsString("own-weapon"))))
                .andExpect(content().string(not(containsString("own-hands"))));
        mvc.perform(get("/avatar/bard-2.svg").param("wear", "element-weapon").session(player.session()))
                .andExpect(content().string(containsString("<g class=\"own-hands\">")));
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
    void theOutlineForTheAuraLeavesTheEffectsOut() throws Exception {
        mvc.perform(get("/avatar/sorcerer-3.svg").param("wear", "glowing-eyes,element-weapon").session(player.session()))
                .andExpect(content().string(containsString("<g class=\"glowing-eyes\">")))
                .andExpect(content().string(containsString("filter=\"url(#element)\"")));
        mvc.perform(get("/avatar/sorcerer-3.svg").param("wear", "glowing-eyes,element-weapon").param("effects", "false")
                        .session(player.session()))
                .andExpect(content().string(not(containsString("glowing-eyes"))))
                .andExpect(content().string(not(containsString("url(#element)"))));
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
    void theAvatarNeedsALogin() throws Exception {
        mvc.perform(get("/avatar/bard-1.svg")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyItemForSaleHasAPictureAndIsDrawnOnEveryPose() {
        List<String> sold = jdbc.sql("SELECT art FROM item WHERE for_sale ORDER BY id").query(String.class).list();

        assertThat(sold).hasSize(35).doesNotContainNull().doesNotHaveDuplicates();
        for (String item : sold) {
            assertThat(new ClassPathResource("static/img/items/" + item + ".svg").exists()).as(item).isTrue();
            for (String pose : POSES) {
                String svg = art.compose(pose, Set.of(item), true).orElseThrow();
                String mark = item.equals("element-weapon") ? "url(#element)" : "<g class=\"" + item;
                assertThat(svg).as(item + " on " + pose).contains(mark);
            }
        }
    }
}
