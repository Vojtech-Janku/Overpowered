package io.github.vojtechjanku.overpowered.skill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Class skills against a real Postgres: one skill per class, charged by the Aura the player gains
 * since the last use. Aura is put in by SQL, as events on past days, so a test charges a skill
 * without playing for days.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClassSkillIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- The charge ---------------------------------------------------------------------------

    @Test
    void eachClassHasItsSkill() throws Exception {
        Map<String, String> skills = Map.of(
                "FIGHTER", "DEVASTATING_BLOW",
                "SORCERER", "ASTRAL_BOLT",
                "BARD", "INSPIRING_SHOUT");
        for (var entry : skills.entrySet()) {
            skill(players.register(entry.getKey()))
                    .andExpect(jsonPath("$.code").value(entry.getValue()))
                    .andExpect(jsonPath("$.full").value(20));
        }
    }

    @Test
    void theSkillChargesWithAuraGainedAndLossesDoNotDrainIt() throws Exception {
        var player = players.register("FIGHTER");
        long gained = auraGained(player);
        assertThat(gained).isLessThan(5);

        skill(player)
                .andExpect(jsonPath("$.charge").value(gained))
                .andExpect(jsonPath("$.ready").value(false));

        aura(player, "PERFECT_DAY", 10, 1);
        skill(player).andExpect(jsonPath("$.charge").value(gained + 10));

        aura(player, "MISSED_DAY", -5, 2);
        skill(player).andExpect(jsonPath("$.charge").value(gained + 10));

        aura(player, "PERFECT_DAY", 15, 3);
        skill(player)
                .andExpect(jsonPath("$.charge").value(20))
                .andExpect(jsonPath("$.ready").value(true));
    }

    // --- Login --------------------------------------------------------------------------------

    @Test
    void skillsNeedALogin() throws Exception {
        mvc.perform(get("/api/me/skill")).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions skill(Player player) throws Exception {
        return mvc.perform(get("/api/me/skill").session(player.session())).andExpect(status().isOk());
    }

    /** An Aura event on a past day: {@code daysAgo} must differ per source, as the day is unique. */
    private void aura(Player player, String source, int amount, int daysAgo) {
        jdbc.sql("""
                        INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                        VALUES (:userId, 'AURA', :amount, :source, :day, now())
                        """)
                .param("userId", player.id())
                .param("amount", amount)
                .param("source", source)
                .param("day", LocalDate.now().minusDays(daysAgo))
                .update();
    }

    private long auraGained(Player player) {
        return jdbc.sql("""
                        SELECT COALESCE(SUM(amount), 0) FROM xp_event
                        WHERE user_id = :userId AND stat = 'AURA' AND amount > 0
                        """)
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }
}
