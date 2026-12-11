package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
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
 * A player's own habits: create, list, switch on and off. V1.1 seeds the types used
 * here: STUDY (min), RUN (km), WRITE_A_POEM (times). The day caps are 480 min and 50 km.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OwnHabitsIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    HabitService habitService;

    @Test
    void aNewHabitIsCreatedAndOnTodaysList() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "Study Spring", "activityTypeCode": "STUDY", "threshold": 30}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Study Spring"))
                .andExpect(jsonPath("$.threshold").value(30))
                .andExpect(jsonPath("$.active").value(true));

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Study Spring"))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
    }

    @Test
    void aMissingThresholdMeansOne() throws Exception {
        create(newPlayer(), """
                {"title": "A poem a day", "activityTypeCode": "WRITE_A_POEM"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.threshold").value(1));
    }

    @Test
    void anUnknownTypeIsABadRequest() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "Fly", "activityTypeCode": "TELEPORT", "threshold": 1}
                """)
                .andExpect(status().isBadRequest());

        assertThat(countHabits(userIdOf(player))).isZero();
    }

    @Test
    void aThresholdAboveTheDayCapIsABadRequest() throws Exception {
        var player = newPlayer();

        // 51 km could never be logged in one day (cap 50), and a tap a day would mint XP.
        create(player, """
                {"title": "Ultra", "activityTypeCode": "RUN", "threshold": 51}
                """)
                .andExpect(status().isBadRequest());
        create(player, """
                {"title": "Marathon-ish", "activityTypeCode": "RUN", "threshold": 50}
                """)
                .andExpect(status().isCreated());

        assertThat(countHabits(userIdOf(player))).isEqualTo(1);
    }

    @Test
    void invalidBodiesAreBadRequests() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "", "activityTypeCode": "RUN", "threshold": 1}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Run", "activityTypeCode": "RUN", "threshold": 0}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "%s", "activityTypeCode": "RUN", "threshold": 1}
                """.formatted("x".repeat(65))).andExpect(status().isBadRequest());
    }

    @Test
    void aDuplicateTitleIsAConflict() throws Exception {
        var player = newPlayer();
        String body = """
                {"title": "Run", "activityTypeCode": "RUN", "threshold": 3}
                """;

        create(player, body).andExpect(status().isCreated());
        create(player, body).andExpect(status().isConflict());

        assertThat(countHabits(userIdOf(player))).isEqualTo(1);
    }

    @Test
    void theListShowsSwitchedOffHabitsToo() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run", "RUN", "3");

        setActive(player, habitId, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(habitId))
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(get("/api/me/habits").session(player))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].active").value(false));
    }

    @Test
    void switchingOffKeepsTodayButStopsTomorrow() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run", "RUN", "3");
        long userId = userIdOf(player);

        setActive(player, habitId, false).andExpect(status().isOk());

        assertThat(countInstances(habitId)).isEqualTo(1);
        // The generator for a later day skips a switched-off habit.
        habitService.generateFor(userId, LocalDate.now().plusDays(2));
        assertThat(countInstances(habitId)).isEqualTo(1);

        setActive(player, habitId, true).andExpect(status().isOk());
        habitService.generateFor(userId, LocalDate.now().plusDays(2));
        assertThat(countInstances(habitId)).isEqualTo(2);
    }

    @Test
    void switchingBackOnPutsTheHabitOnTodaysList() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run", "RUN", "3");
        setActive(player, habitId, false).andExpect(status().isOk());
        // As if it had been switched off before today: yesterday's instance is its last one.
        jdbc.sql("UPDATE habit_instance SET period_start = period_start - 1 WHERE habit_id = :habitId")
                .param("habitId", habitId)
                .update();

        setActive(player, habitId, true).andExpect(status().isOk());

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Run"))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
    }

    @Test
    void anotherPlayersHabitIsNotFound() throws Exception {
        long habitId = createAndGetId(newPlayer(), "Run", "RUN", "3");

        setActive(newPlayer(), habitId, false).andExpect(status().isNotFound());
        setActive(newPlayer(), Long.MAX_VALUE, false).andExpect(status().isNotFound());

        assertThat(jdbc.sql("SELECT active FROM habit WHERE id = :id")
                .param("id", habitId).query(Boolean.class).single()).isTrue();
    }

    @Test
    void aPatchWithoutActiveIsABadRequest() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run", "RUN", "3");

        mvc.perform(patch("/api/me/habits/{id}", habitId).session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownHabitsNeedALogin() throws Exception {
        mvc.perform(get("/api/me/habits")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/habits").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Run", "activityTypeCode": "RUN", "threshold": 3}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/me/habits/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active": false}
                                """))
                .andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions create(MockHttpSession player, String json) throws Exception {
        return mvc.perform(post("/api/me/habits").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private long createAndGetId(MockHttpSession player, String title, String type, String threshold)
            throws Exception {
        var result = create(player, """
                {"title": "%s", "activityTypeCode": "%s", "threshold": %s}
                """.formatted(title, type, threshold))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private ResultActions setActive(MockHttpSession player, long habitId, boolean active) throws Exception {
        return mvc.perform(patch("/api/me/habits/{id}", habitId).session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"active": %s}
                        """.formatted(active)));
    }

    /** Registers a fresh Bard and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "o" + UUID.randomUUID().toString().substring(0, 12);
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

    private int countInstances(long habitId) {
        return jdbc.sql("SELECT count(*) FROM habit_instance WHERE habit_id = :habitId")
                .param("habitId", habitId)
                .query(Integer.class)
                .single();
    }
}
