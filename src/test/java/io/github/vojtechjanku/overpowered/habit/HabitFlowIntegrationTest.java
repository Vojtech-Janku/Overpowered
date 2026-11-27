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

    // --- Helpers ------------------------------------------------------------------------------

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
