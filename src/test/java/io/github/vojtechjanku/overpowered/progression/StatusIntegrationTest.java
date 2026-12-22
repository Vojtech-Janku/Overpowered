package io.github.vojtechjanku.overpowered.progression;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** The status bar: everything about the player that every place shows. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatusIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    /** The player's own day, which a page uses to count from (a questline's deadline). */
    @Test
    void theStatusSaysThePlayersOwnDay() throws Exception {
        var player = players.register("BARD", "Pacific/Kiritimati");

        statusOf(player).andExpect(jsonPath("$.today")
                .value(java.time.LocalDate.now(java.time.ZoneId.of("Pacific/Kiritimati")).toString()));
    }

    @Test
    void aNewPlayerStartsFromNothingOnDayOne() throws Exception {
        var player = players.register("FIGHTER");

        statusOf(player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classCode").value("FIGHTER"))
                .andExpect(jsonPath("$.className").value("Fighter"))
                .andExpect(jsonPath("$.mainStat").value("STR"))
                .andExpect(jsonPath("$.silhouette").doesNotExist()) // picked on the first Aura Farm visit
                .andExpect(jsonPath("$.aura").value(0))
                .andExpect(jsonPath("$.gold").value(0))
                .andExpect(jsonPath("$.cracks").doesNotExist())
                .andExpect(jsonPath("$.gilded").doesNotExist())
                .andExpect(jsonPath("$.fallenDay").doesNotExist())
                .andExpect(jsonPath("$.dayNumber").value(1))
                .andExpect(jsonPath("$.marketOpen").value(false))
                .andExpect(jsonPath("$.stats[*].code", contains("STR", "INT", "CHA", "DEX", "TEN")))
                .andExpect(jsonPath("$.stats[0].level").value(0))
                .andExpect(jsonPath("$.stats[0].xpForNextLevel").value(60))
                .andExpect(jsonPath("$.equipped.length()").value(0))
                .andExpect(jsonPath("$.guild").doesNotExist());
    }

    @Test
    void theStatusAddsUpXpGoldAndTheGuild() throws Exception {
        var player = players.register("FIGHTER");
        players.newGuild(player);
        players.registeredDaysAgo(player, 2);

        players.doQuest(player, "HARD", "[\"STR\"]").andExpect(status().isOk());
        players.doQuest(player, "HARD", "[\"STR\"]").andExpect(status().isOk());

        statusOf(player)
                .andExpect(jsonPath("$.stats[0].code").value("STR"))
                .andExpect(jsonPath("$.stats[0].totalXp").value(100))
                .andExpect(jsonPath("$.stats[0].level").value(1))
                .andExpect(jsonPath("$.stats[1].totalXp").value(0))
                .andExpect(jsonPath("$.gold").value(40))
                .andExpect(jsonPath("$.dayNumber").value(3))
                .andExpect(jsonPath("$.marketOpen").value(true))
                .andExpect(jsonPath("$.guild.name").value("Testers"));
    }

    @Test
    void theSilhouetteIsOneOfFive() throws Exception {
        var player = players.register("BARD");

        silhouette(player, 5).andExpect(status().isOk()).andExpect(jsonPath("$.silhouette").value(5));
        silhouette(player, 0).andExpect(status().isBadRequest());
        silhouette(player, 6).andExpect(status().isBadRequest());

        statusOf(player).andExpect(jsonPath("$.silhouette").value(5));
    }

    @Test
    void theStatusNeedsALogin() throws Exception {
        mvc.perform(get("/api/me/status")).andExpect(status().isUnauthorized());
    }

    private ResultActions statusOf(Player player) throws Exception {
        return mvc.perform(get("/api/me/status").session(player.session()));
    }

    private ResultActions silhouette(Player player, int silhouette) throws Exception {
        return mvc.perform(patch("/api/me/silhouette").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"silhouette": %d}
                        """.formatted(silhouette)));
    }
}
