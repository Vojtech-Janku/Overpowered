package io.github.vojtechjanku.overpowered.habit;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Picking starter habits after registering, against a real Postgres. V4 seeds the Bard pack used
 * here: "Write a poem" and "Draw something". Every test registers its own player, because all
 * test classes share one database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HabitFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void starterHabitsAreThePackOfThePlayersClass() throws Exception {
        mvc.perform(get("/api/me/starter-habits").session(newPlayer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].title", containsInAnyOrder("Write a poem", "Draw something")));
    }

    @Test
    void pickedStarterHabitsBecomeHabitsWithAnOpenInstanceToday() throws Exception {
        var player = newPlayer();

        pick(player, "Write a poem", "Draw something")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].active", containsInAnyOrder(true, true)));

        long userId = userIdOf(player);
        assertThat(countHabits(userId)).isEqualTo(2);
        assertThat(countOpenInstances(userId)).isEqualTo(2);
    }

    @Test
    void onlyThePickedTitlesAreCopied() throws Exception {
        var player = newPlayer();

        pick(player, "Write a poem").andExpect(status().isOk());

        assertThat(countHabits(userIdOf(player))).isEqualTo(1);
    }

    @Test
    void pickingTheSameHabitsAgainChangesNothing() throws Exception {
        var player = newPlayer();

        pick(player, "Write a poem", "Draw something").andExpect(status().isOk());
        pick(player, "Write a poem", "Draw something").andExpect(status().isOk());

        long userId = userIdOf(player);
        assertThat(countHabits(userId)).isEqualTo(2);
        assertThat(countOpenInstances(userId)).isEqualTo(2);
    }

    @Test
    void aTitleOutsideThePlayersPackIsABadRequestAndAddsNothing() throws Exception {
        var player = newPlayer();

        // "Do 10 push-ups" exists, but in the Fighter pack: a Bard cannot pick it.
        pick(player, "Write a poem", "Do 10 push-ups").andExpect(status().isBadRequest());
        pick(player, "Teleport").andExpect(status().isBadRequest());

        assertThat(countHabits(userIdOf(player))).isEqualTo(0);
    }

    @Test
    void anEmptyPickIsABadRequest() throws Exception {
        mvc.perform(post("/api/me/starter-habits").session(newPlayer()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"titles": []}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void starterHabitsNeedALogin() throws Exception {
        mvc.perform(get("/api/me/starter-habits")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/starter-habits").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"titles": ["Write a poem"]}
                                """))
                .andExpect(status().isUnauthorized());
    }

    // --- Today's list and the tap (steps 7 and 8) ---------------------------------------------

    @Test
    void todaysListShowsThePickedHabitsAsOpen() throws Exception {
        var player = newPlayer();
        pick(player, "Write a poem", "Draw something").andExpect(status().isOk());

        mvc.perform(get("/api/habits").session(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].status", containsInAnyOrder("OPEN", "OPEN")));
    }

    @Test
    void aTapCompletesTheHabitAndPaysItsXp() throws Exception {
        var player = newPlayer();
        long instanceId = pickPoemAndGetInstanceId(player);

        tap(player, instanceId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instanceId").value(instanceId))
                .andExpect(jsonPath("$.status").value("DONE"));

        // V4: a poem gives 10 INT and 5 CHA per time, and the tap logs the threshold (1).
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'INT')].totalXp").value(10))
                .andExpect(jsonPath("$.stats[?(@.code == 'CHA')].totalXp").value(5));
    }

    @Test
    void aSecondTapChangesNothing() throws Exception {
        var player = newPlayer();
        long instanceId = pickPoemAndGetInstanceId(player);

        tap(player, instanceId).andExpect(status().isOk());
        tap(player, instanceId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'INT')].totalXp").value(10));
    }

    @Test
    void aMatchingActivityLoggedByHandCompletesTheHabitToo() throws Exception {
        var player = newPlayer();
        long instanceId = pickPoemAndGetInstanceId(player);

        // No tap: the ordinary activity endpoint, the same type and enough of it.
        mvc.perform(post("/api/activities").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityTypeCode": "WRITE_A_POEM", "amount": 1, "clientRequestId": "%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated());

        assertThat(statusOf(instanceId)).isEqualTo("DONE");
    }

    @Test
    void anActivityOfAnotherTypeLeavesTheHabitOpen() throws Exception {
        var player = newPlayer();
        long instanceId = pickPoemAndGetInstanceId(player);

        mvc.perform(post("/api/activities").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityTypeCode": "RUN", "amount": 5, "clientRequestId": "%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated());

        assertThat(statusOf(instanceId)).isEqualTo("OPEN");
    }

    @Test
    void anotherPlayersInstanceIsNotFound() throws Exception {
        long instanceId = pickPoemAndGetInstanceId(newPlayer());
        var someoneElse = newPlayer();

        tap(someoneElse, instanceId).andExpect(status().isNotFound());

        assertThat(statusOf(instanceId)).isEqualTo("OPEN");
    }

    @Test
    void anUnknownInstanceIsNotFound() throws Exception {
        tap(newPlayer(), Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    void anInstanceFromAnotherDayCannotBeTapped() throws Exception {
        var player = newPlayer();
        long instanceId = pickPoemAndGetInstanceId(player);
        // Move the instance to yesterday, as if the daily close had not run yet.
        jdbc.sql("UPDATE habit_instance SET period_start = period_start - 1 WHERE id = :id")
                .param("id", instanceId)
                .update();

        tap(player, instanceId).andExpect(status().isConflict());

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void todaysListAndTheTapNeedALogin() throws Exception {
        mvc.perform(get("/api/habits")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/habits/1/complete").with(csrf())).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Picks "Write a poem" and returns the id of today's instance of it. */
    private long pickPoemAndGetInstanceId(MockHttpSession player) throws Exception {
        pick(player, "Write a poem").andExpect(status().isOk());
        var today = mvc.perform(get("/api/habits").session(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andReturn();
        Number id = JsonPath.read(today.getResponse().getContentAsString(), "$[0].instanceId");
        return id.longValue();
    }

    private ResultActions tap(MockHttpSession player, long instanceId) throws Exception {
        return mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player).with(csrf()));
    }

    private String statusOf(long instanceId) {
        return jdbc.sql("SELECT status FROM habit_instance WHERE id = :id")
                .param("id", instanceId)
                .query(String.class)
                .single();
    }

    /** Registers a fresh Bard and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "h" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "long enough", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "BARD"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        session.setAttribute("username", username);
        return session;
    }

    private ResultActions pick(MockHttpSession player, String... titles) throws Exception {
        String json = String.join(", ", java.util.Arrays.stream(titles).map("\"%s\""::formatted).toList());
        return mvc.perform(post("/api/me/starter-habits").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"titles": [%s]}
                        """.formatted(json)));
    }

    /** The database id of the player behind a session, looked up by the username stored in it. */
    private long userIdOf(MockHttpSession player) {
        return jdbc.sql("SELECT id FROM app_user WHERE username = :username")
                .param("username", player.getAttribute("username"))
                .query(Long.class)
                .single();
    }

    private int countHabits(long userId) {
        return jdbc.sql("SELECT count(*) FROM habit WHERE user_id = :userId")
                .param("userId", userId)
                .query(Integer.class)
                .single();
    }

    private int countOpenInstances(long userId) {
        return jdbc.sql("SELECT count(*) FROM habit_instance WHERE user_id = :userId AND status = 'OPEN'")
                .param("userId", userId)
                .query(Integer.class)
                .single();
    }
}
