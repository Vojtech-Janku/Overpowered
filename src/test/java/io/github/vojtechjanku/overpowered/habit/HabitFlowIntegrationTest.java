package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Registration hands out the class's starter habits, and one tap completes one of today's
 * habits and pays for it. V4 and V8 seed the Bard pack used here: "Draw something" (DEX) and
 * "Write a poem" (INT and CHA), both EASY.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HabitFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- Rule 3: nothing to set up ------------------------------------------------------------

    @Test
    void registrationAddsTheStarterHabitsOfTheClassWithTheirStats() throws Exception {
        var player = players.register("BARD");

        mvc.perform(get("/api/me/habits").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", contains("Draw something", "Write a poem")))
                .andExpect(jsonPath("$[0].difficulty").value("EASY"))
                .andExpect(jsonPath("$[0].stats", contains("DEX")))
                .andExpect(jsonPath("$[1].stats", contains("INT", "CHA")))
                .andExpect(jsonPath("$[*].active", contains(true, true)));
    }

    @Test
    void eachClassGetsItsOwnPack() throws Exception {
        var fighter = players.register("FIGHTER");
        var sorcerer = players.register("SORCERER");

        mvc.perform(get("/api/me/habits").session(fighter.session()))
                .andExpect(jsonPath("$[*].title", contains("Do 10 push-ups", "Run 1 kilometer")))
                .andExpect(jsonPath("$[1].stats", contains("STR", "TEN")));
        mvc.perform(get("/api/me/habits").session(sorcerer.session()))
                .andExpect(jsonPath("$[*].title", contains("Explain how an object works", "Read from a book")));
    }

    @Test
    void todaysListHasTheStarterHabitsOpenFromTheFirstMinute() throws Exception {
        var player = players.register("BARD");

        mvc.perform(get("/api/habits").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].status", contains("OPEN", "OPEN")))
                .andExpect(jsonPath("$[*].streak", contains(0, 0)))
                .andExpect(jsonPath("$[1].title").value("Write a poem"))
                .andExpect(jsonPath("$[1].habitId").isNumber())
                .andExpect(jsonPath("$[1].difficulty").value("EASY"))
                .andExpect(jsonPath("$[1].stats", contains("INT", "CHA")));
    }

    // --- The tap ------------------------------------------------------------------------------

    @Test
    void aTapCompletesTheHabitAndPaysItsXpAndGold() throws Exception {
        var player = players.register("BARD");
        long instanceId = poemInstanceId(player);

        // EASY is 10 XP over INT and CHA, 5 each, and 5 gold.
        tap(player, instanceId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habit.instanceId").value(instanceId))
                .andExpect(jsonPath("$.habit.status").value("DONE"))
                .andExpect(jsonPath("$.habit.streak").value(1))
                .andExpect(jsonPath("$.reward.xp[0].stat").value("INT"))
                .andExpect(jsonPath("$.reward.xp[0].amount").value(5))
                .andExpect(jsonPath("$.reward.xp[1].stat").value("CHA"))
                .andExpect(jsonPath("$.reward.xp[1].amount").value(5))
                .andExpect(jsonPath("$.reward.gold").value(5))
                .andExpect(jsonPath("$.reward.damage").value(0));

        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.stats[?(@.code == 'INT')].totalXp").value(5))
                .andExpect(jsonPath("$.stats[?(@.code == 'CHA')].totalXp").value(5))
                .andExpect(jsonPath("$.gold").value(5));
    }

    @Test
    void aSecondTapReturnsTheSameAnswerAndPaysNothingMore() throws Exception {
        var player = players.register("BARD");
        long instanceId = poemInstanceId(player);

        String first = tap(player, instanceId).andReturn().getResponse().getContentAsString();
        String second = tap(player, instanceId).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(activities(player)).isEqualTo(1);
        assertThat(players.totalXp(player, "INT")).isEqualTo(5);
    }

    @Test
    void anotherPlayersInstanceIsNotFound() throws Exception {
        long instanceId = poemInstanceId(players.register("BARD"));
        var someoneElse = players.register("BARD");

        tap(someoneElse, instanceId).andExpect(status().isNotFound());

        assertThat(statusOf(instanceId)).isEqualTo("OPEN");
    }

    @Test
    void anUnknownInstanceIsNotFound() throws Exception {
        tap(players.register("BARD"), Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    void anInstanceFromAnotherDayCannotBeTapped() throws Exception {
        var player = players.register("BARD");
        long instanceId = poemInstanceId(player);
        // Move the instance to yesterday, as if the daily close had not run yet.
        jdbc.sql("UPDATE habit_instance SET period_start = period_start - 1 WHERE id = :id")
                .param("id", instanceId)
                .update();

        tap(player, instanceId).andExpect(status().isConflict());

        assertThat(activities(player)).isZero();
    }

    @Test
    void aFailedInstanceCannotBeTapped() throws Exception {
        var player = players.register("BARD");
        long instanceId = poemInstanceId(player);
        jdbc.sql("UPDATE habit_instance SET status = 'FAILED' WHERE id = :id").param("id", instanceId).update();

        tap(player, instanceId).andExpect(status().isConflict());

        assertThat(activities(player)).isZero();
    }

    @Test
    void aDoneInstanceWithoutItsActivityIsNotPaidAgain() throws Exception {
        var player = players.register("BARD");
        long instanceId = poemInstanceId(player);
        // Before V8, a logged activity could complete a habit without being tied to it.
        jdbc.sql("UPDATE habit_instance SET status = 'DONE', completed_at = now() WHERE id = :id")
                .param("id", instanceId)
                .update();

        tap(player, instanceId).andExpect(status().isConflict());

        assertThat(activities(player)).isZero();
        assertThat(players.totalXp(player, "INT")).isZero();
    }

    @Test
    void todaysListAndTheTapNeedALogin() throws Exception {
        mvc.perform(get("/api/habits")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/habits/1/complete").with(csrf())).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Today's instance of "Write a poem", the second habit in title order. */
    private long poemInstanceId(Player player) throws Exception {
        var today = mvc.perform(get("/api/habits").session(player.session()))
                .andExpect(status().isOk())
                .andReturn();
        List<Number> ids = JsonPath.read(today.getResponse().getContentAsString(),
                "$[?(@.title == 'Write a poem')].instanceId");
        return ids.getFirst().longValue();
    }

    private ResultActions tap(Player player, long instanceId) throws Exception {
        return mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player.session()).with(csrf()));
    }

    private String statusOf(long instanceId) {
        return jdbc.sql("SELECT status FROM habit_instance WHERE id = :id")
                .param("id", instanceId)
                .query(String.class)
                .single();
    }

    private int activities(Player player) {
        return jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Integer.class)
                .single();
    }
}
