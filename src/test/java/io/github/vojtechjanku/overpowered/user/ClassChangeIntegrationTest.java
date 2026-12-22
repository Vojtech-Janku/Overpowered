package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * A player can change class: everything they earned stays (Aura, gold, levels, gear, habits, the
 * guild), and the class's own things change: its skill, its main stat, and its silhouettes, so
 * the player picks one again.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClassChangeIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void aNewClassKeepsWhatWasEarnedAndAsksForANewSilhouette() throws Exception {
        Player player = players.register("FIGHTER");
        players.doQuest(player, "HARD", "[\"STR\"]");
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, bought_at)
                SELECT :userId, i.id, i.slot, now() FROM item i WHERE i.art = 'lantern-pole'
                """)
                .param("userId", player.id())
                .update();
        mvc.perform(patch("/api/me/silhouette").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"silhouette\": 3}"))
                .andExpect(status().isOk());
        String before = statusOf(player).andReturn().getResponse().getContentAsString();

        changeClass(player, "SORCERER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classCode").value("SORCERER"));

        String after = statusOf(player)
                .andExpect(jsonPath("$.classCode").value("SORCERER"))
                .andExpect(jsonPath("$.className").value("Sorcerer"))
                .andExpect(jsonPath("$.mainStat").value("INT"))
                .andExpect(jsonPath("$.silhouette").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        for (String kept : new String[] {"$.aura", "$.gold", "$.stats", "$.equipped"}) {
            assertThat((Object) JsonPath.read(after, kept)).as(kept).isEqualTo(JsonPath.read(before, kept));
        }
        mvc.perform(get("/api/me/skill").session(player.session()))
                .andExpect(jsonPath("$.code").value("ASTRAL_BOLT"));
    }

    @Test
    void theNewClassMustBeAnotherRealClass() throws Exception {
        Player player = players.register("BARD");

        changeClass(player, "NECROMANCER").andExpect(status().isBadRequest());
        changeClass(player, "BARD").andExpect(status().isConflict());
        mvc.perform(patch("/api/me/class").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        statusOf(player).andExpect(jsonPath("$.classCode").value("BARD"));
    }

    @Test
    void changingClassNeedsALogin() throws Exception {
        mvc.perform(patch("/api/me/class").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"classCode\": \"BARD\"}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions statusOf(Player player) throws Exception {
        return mvc.perform(get("/api/me/status").session(player.session()));
    }

    private ResultActions changeClass(Player player, String classCode) throws Exception {
        return mvc.perform(patch("/api/me/class").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"classCode": "%s"}
                        """.formatted(classCode)));
    }
}
