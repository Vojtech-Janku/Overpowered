package io.github.vojtechjanku.overpowered.quest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/**
 * Quests from the HTTP request to the XP and gold ledgers, against a real Postgres: created in
 * one line, paid once, limited per day, deleted only while open.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class QuestFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- Creating -----------------------------------------------------------------------------

    @Test
    void aQuestIsCreatedOpenWithItsStatsInStatOrder() throws Exception {
        var player = players.register("BARD");

        create(player, """
                {"title": "  Learn a chord  ", "difficulty": "MEDIUM", "stats": ["TEN", "STR"]}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Learn a chord"))
                .andExpect(jsonPath("$.difficulty").value("MEDIUM"))
                .andExpect(jsonPath("$.stats", contains("STR", "TEN")))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.completedAt").doesNotExist());
    }

    @Test
    void noStatsMeansTheMainStatOfTheClass() throws Exception {
        var fighter = players.register("FIGHTER");
        var sorcerer = players.register("SORCERER");

        create(fighter, """
                {"title": "Move the wardrobe", "difficulty": "EASY"}
                """).andExpect(jsonPath("$.stats", contains("STR")));
        create(sorcerer, """
                {"title": "Read the manual", "difficulty": "EASY", "stats": []}
                """).andExpect(jsonPath("$.stats", contains("INT")));
    }

    @Test
    void invalidQuestsAreBadRequests() throws Exception {
        var player = players.register("BARD");

        create(player, """
                {"title": " ", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "%s", "difficulty": "EASY"}
                """.formatted("x".repeat(65))).andExpect(status().isBadRequest());
        create(player, """
                {"title": "No difficulty"}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Epic", "difficulty": "EPIC"}
                """).andExpect(status().isBadRequest());
        // Aura cannot be trained: it is not one of the five stats.
        create(player, """
                {"title": "Look cool", "difficulty": "EASY", "stats": ["AURA"]}
                """).andExpect(status().isBadRequest());

        mvc.perform(get("/api/me/quests").session(player.session())).andExpect(jsonPath("$", empty()));
    }

    @Test
    void atMostThirtyQuestsCanBeOpen() throws Exception {
        var player = players.register("BARD");
        for (int i = 1; i <= 30; i++) {
            players.newQuest(player, "Quest " + i, "EASY", "[]");
        }

        create(player, """
                {"title": "One too many", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());

        // Finishing one makes room again.
        long first = jdbc.sql("SELECT MIN(id) FROM quest WHERE user_id = :userId")
                .param("userId", player.id()).query(Long.class).single();
        players.completeQuest(player, first).andExpect(status().isOk());
        create(player, """
                {"title": "Room again", "difficulty": "EASY"}
                """).andExpect(status().isCreated());
    }

    // --- Completing and the reward ------------------------------------------------------------

    @Test
    void completingPaysTheXpSplitWithTheRemainderToTheEarlierStat() throws Exception {
        var player = players.register("BARD");
        long questId = players.newQuest(player, "Hike", "MEDIUM", "[\"TEN\", \"STR\"]");

        // MEDIUM is 25 XP over STR and TEN: 13 + 12, the odd point to STR, the earlier stat.
        players.completeQuest(player, questId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quest.id").value(questId))
                .andExpect(jsonPath("$.quest.status").value("DONE"))
                .andExpect(jsonPath("$.quest.completedAt").isString())
                .andExpect(jsonPath("$.reward.xp.length()").value(2))
                .andExpect(jsonPath("$.reward.xp[0].stat").value("STR"))
                .andExpect(jsonPath("$.reward.xp[0].amount").value(13))
                .andExpect(jsonPath("$.reward.xp[1].stat").value("TEN"))
                .andExpect(jsonPath("$.reward.xp[1].amount").value(12))
                .andExpect(jsonPath("$.reward.gold").value(10))
                .andExpect(jsonPath("$.reward.aura").value(0))
                .andExpect(jsonPath("$.reward.damage").value(0))
                .andExpect(jsonPath("$.reward.killingBlow").value(false));

        assertThat(players.totalXp(player, "STR")).isEqualTo(13);
        assertThat(players.totalXp(player, "TEN")).isEqualTo(12);
        assertThat(players.gold(player)).isEqualTo(10);
    }

    @Test
    void tickingMoreStatsNeverPaysMore() throws Exception {
        var player = players.register("BARD");

        // HARD is 50 XP: over all five stats it is 10 each, still 50 in total.
        players.doQuest(player, "HARD", "[\"STR\", \"INT\", \"CHA\", \"DEX\", \"TEN\"]")
                .andExpect(jsonPath("$.reward.xp.length()").value(5))
                .andExpect(jsonPath("$.reward.xp[*].amount", contains(10, 10, 10, 10, 10)));

        assertThat(totalStatXp(player)).isEqualTo(50);
    }

    @Test
    void aRepeatedCompletionReturnsTheSameAnswerAndPaysOnce() throws Exception {
        var player = players.register("BARD");
        long questId = players.newQuest(player, "Hike", "MEDIUM", "[\"TEN\", \"STR\"]");

        String first = players.completeQuest(player, questId).andReturn().getResponse().getContentAsString();
        String second = players.completeQuest(player, questId)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(activities(player)).isEqualTo(1);
        assertThat(players.totalXp(player, "STR")).isEqualTo(13);
        assertThat(players.gold(player)).isEqualTo(10);
    }

    @Test
    void onlyTenQuestsADayPayAndTheEleventhStillCompletes() throws Exception {
        var player = players.register("BARD");
        for (int i = 0; i < 10; i++) {
            players.doQuest(player, "EASY", "[\"STR\"]").andExpect(jsonPath("$.reward.xp[0].amount").value(10));
        }

        players.doQuest(player, "HARD", "[\"STR\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quest.status").value("DONE"))
                .andExpect(jsonPath("$.reward.xp", empty()))
                .andExpect(jsonPath("$.reward.gold").value(0));

        assertThat(players.totalXp(player, "STR")).isEqualTo(100);
        assertThat(players.gold(player)).isEqualTo(50);
        assertThat(activities(player)).isEqualTo(11);
    }

    @Test
    void anotherPlayersQuestIsNotFound() throws Exception {
        long questId = players.newQuest(players.register("BARD"), "Mine", "EASY", "[]");
        var someoneElse = players.register("BARD");

        players.completeQuest(someoneElse, questId).andExpect(status().isNotFound());
        players.completeQuest(someoneElse, Long.MAX_VALUE).andExpect(status().isNotFound());
        mvc.perform(delete("/api/me/quests/{id}", questId).session(someoneElse.session()).with(csrf()))
                .andExpect(status().isNotFound());
    }

    // --- The list -----------------------------------------------------------------------------

    @Test
    void theListShowsOpenQuestsOldestFirstThenThoseDoneToday() throws Exception {
        var player = players.register("BARD");
        long first = players.newQuest(player, "First", "EASY", "[]");
        players.newQuest(player, "Second", "EASY", "[]");
        long done = players.newQuest(player, "Done", "EASY", "[]");
        long doneYesterday = players.newQuest(player, "Done yesterday", "EASY", "[]");
        players.completeQuest(player, done);
        players.completeQuest(player, doneYesterday);
        jdbc.sql("UPDATE quest SET completed_at = completed_at - interval '1 day' WHERE id = :id")
                .param("id", doneYesterday).update();

        mvc.perform(get("/api/me/quests").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", contains("First", "Second", "Done")))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[2].status").value("DONE"));
    }

    // --- Deleting -----------------------------------------------------------------------------

    @Test
    void anOpenQuestCanBeDeletedAndADoneOneCannot() throws Exception {
        var player = players.register("BARD");
        long open = players.newQuest(player, "Maybe later", "EASY", "[\"CHA\"]");
        long done = players.newQuest(player, "Did it", "EASY", "[]");
        players.completeQuest(player, done);

        mvc.perform(delete("/api/me/quests/{id}", open).session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/me/quests/{id}", done).session(player.session()).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/me/quests/{id}", open).session(player.session()).with(csrf()))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/me/quests").session(player.session()))
                .andExpect(jsonPath("$[*].title", contains("Did it")));
    }

    @Test
    void questsNeedALogin() throws Exception {
        mvc.perform(get("/api/me/quests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/quests").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Sneak", "difficulty": "EASY"}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/quests/1/complete").with(csrf())).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions create(Player player, String json) throws Exception {
        return mvc.perform(post("/api/me/quests").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private int activities(Player player) {
        return jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Integer.class)
                .single();
    }

    private long totalStatXp(Player player) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat <> 'AURA'")
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }
}
