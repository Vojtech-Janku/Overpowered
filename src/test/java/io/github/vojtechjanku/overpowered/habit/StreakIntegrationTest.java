package io.github.vojtechjanku.overpowered.habit;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
 * Per-habit streaks (step 12): consecutive DONE days of one habit, ending today or yesterday.
 * The past is written straight into habit_instance with SQL, relative to the player's local
 * today (Europe/Prague), so no clock has to move.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StreakIntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void aNewHabitHasNoStreak() throws Exception {
        var player = newPlayer();
        createHabit(player, "Read");

        todaysList(player).andExpect(jsonPath("$[0].streak").value(0));
    }

    @Test
    void daysInARowEndingYesterdayCountAndAnOpenTodayDoesNotBreakThem() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -3, -2, -1);

        todaysList(player).andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].streak").value(3));
    }

    @Test
    void todayCountsOnceItIsDone() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -2, -1);
        long instanceId = todaysInstanceId(player);

        mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.streak").value(3));
        todaysList(player).andExpect(jsonPath("$[0].streak").value(3));
    }

    @Test
    void aGapStartsTheStreakAgain() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -6, -5, -4, -2, -1); // -3 missing

        todaysList(player).andExpect(jsonPath("$[0].streak").value(2));
    }

    @Test
    void aStreakThatEndedBeforeYesterdayIsOver() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -5, -4, -3);

        todaysList(player).andExpect(jsonPath("$[0].streak").value(0));
    }

    @Test
    void eachHabitHasItsOwnStreak() throws Exception {
        var player = newPlayer();
        long read = createHabit(player, "Read");
        long poem = createHabit(player, "Rhyme");
        doneOn(player, read, -3, -2, -1);
        doneOn(player, poem, -1);

        todaysList(player)
                .andExpect(jsonPath("$[?(@.title == 'Read')].streak").value(3))
                .andExpect(jsonPath("$[?(@.title == 'Rhyme')].streak").value(1));
    }

    @Test
    void anotherPlayersDaysDontCount() throws Exception {
        var player = newPlayer();
        var someoneElse = newPlayer();
        createHabit(player, "Read");
        long theirs = createHabit(someoneElse, "Read");
        doneOn(someoneElse, theirs, -2, -1);

        todaysList(player).andExpect(jsonPath("$[0].streak").value(0));
    }

    /**
     * Red until your task is done: {@code GET /api/me/status} gets a {@code habits} field with
     * today's habits, the same items as {@code GET /api/habits}.
     */
    @Test
    void theStatusShowsTodaysHabitsWithTheirStreaks() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -2, -1);

        mvc.perform(get("/api/me/status").session(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habits.length()").value(1))
                .andExpect(jsonPath("$.habits[0].title").value("Read"))
                .andExpect(jsonPath("$.habits[0].streak").value(2))
                .andExpect(jsonPath("$.stats[?(@.code == 'AURA')]").exists());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions todaysList(MockHttpSession player) throws Exception {
        return mvc.perform(get("/api/habits").session(player)).andExpect(status().isOk());
    }

    /** Creates a yes/no habit (one poem) and returns its id; today's OPEN instance comes with it. */
    private long createHabit(MockHttpSession player, String title) throws Exception {
        var result = mvc.perform(post("/api/me/habits").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "activityTypeCode": "WRITE_A_POEM"}
                                """.formatted(title)))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long todaysInstanceId(MockHttpSession player) throws Exception {
        var result = todaysList(player).andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$[0].instanceId");
        return id.longValue();
    }

    /** Writes a DONE instance of the habit for each day, given as an offset from today (-1 = yesterday). */
    private void doneOn(MockHttpSession player, long habitId, int... offsets) {
        long userId = userIdOf(player);
        LocalDate today = LocalDate.now(PRAGUE);
        for (int offset : offsets) {
            jdbc.sql("""
                    INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                    VALUES (:habitId, :userId, :day, 'DONE', now())
                    """)
                    .param("habitId", habitId)
                    .param("userId", userId)
                    .param("day", today.plusDays(offset))
                    .update();
        }
    }

    /** Registers a fresh Bard and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "s" + UUID.randomUUID().toString().substring(0, 12);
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
}
