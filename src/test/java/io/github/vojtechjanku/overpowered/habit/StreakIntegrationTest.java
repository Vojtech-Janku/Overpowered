package io.github.vojtechjanku.overpowered.habit;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
 * Per-habit streaks: one habit's DONE days since the day it was last missed. Days it was not due
 * neither count nor break the streak.
 * The past is written straight into habit_instance with SQL, relative to the player's local
 * today (Europe/Prague), so no clock has to move. The players' starter habits are on today's
 * list too, so the tests pick their habit by title.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StreakIntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final String READ_STREAK = "$[?(@.title == 'Read')].streak";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void aNewHabitHasNoStreak() throws Exception {
        var player = newPlayer();
        createHabit(player, "Read");

        todaysList(player).andExpect(jsonPath(READ_STREAK).value(0));
    }

    @Test
    void daysInARowEndingYesterdayCountAndAnOpenTodayDoesNotBreakThem() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -3, -2, -1);

        todaysList(player).andExpect(jsonPath("$[?(@.title == 'Read')].status").value("OPEN"))
                .andExpect(jsonPath(READ_STREAK).value(3));
    }

    @Test
    void todayCountsOnceItIsDone() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -2, -1);
        long instanceId = todaysInstanceId(player, "Read");

        mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habit.status").value("DONE"))
                .andExpect(jsonPath("$.habit.streak").value(3));
        todaysList(player).andExpect(jsonPath(READ_STREAK).value(3));
    }

    @Test
    void aMissedDayStartsTheStreakAgain() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -6, -5, -4, -2, -1);
        failedOn(player, habitId, -3);

        todaysList(player).andExpect(jsonPath(READ_STREAK).value(2));
    }

    @Test
    void aStreakFollowedByMissedDaysIsOver() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -5, -4, -3);
        failedOn(player, habitId, -2, -1);

        todaysList(player).andExpect(jsonPath(READ_STREAK).value(0));
    }

    @Test
    void aDayTheHabitWasNotDueNeitherCountsNorBreaks() throws Exception {
        var player = newPlayer();
        long habitId = createHabit(player, "Read");
        doneOn(player, habitId, -4, -2, -1); // -3: not due, so no day on the list at all

        todaysList(player).andExpect(jsonPath(READ_STREAK).value(3));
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

        todaysList(player).andExpect(jsonPath(READ_STREAK).value(0));
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions todaysList(MockHttpSession player) throws Exception {
        return mvc.perform(get("/api/habits").session(player)).andExpect(status().isOk());
    }

    /** Creates an EASY habit and returns its id; today's OPEN instance comes with it. */
    private long createHabit(MockHttpSession player, String title) throws Exception {
        var result = mvc.perform(post("/api/me/habits").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "difficulty": "EASY"}
                                """.formatted(title)))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long todaysInstanceId(MockHttpSession player, String title) throws Exception {
        var result = todaysList(player).andReturn();
        List<Number> ids = JsonPath.read(result.getResponse().getContentAsString(),
                "$[?(@.title == '%s')].instanceId".formatted(title));
        return ids.getFirst().longValue();
    }

    /** Writes a FAILED instance of the habit for each day, as the daily reset leaves a missed one. */
    private void failedOn(MockHttpSession player, long habitId, int... offsets) {
        long userId = userIdOf(player);
        LocalDate today = LocalDate.now(PRAGUE);
        for (int offset : offsets) {
            jdbc.sql("""
                    INSERT INTO habit_instance (habit_id, user_id, period_start, status)
                    VALUES (:habitId, :userId, :day, 'FAILED')
                    """)
                    .param("habitId", habitId)
                    .param("userId", userId)
                    .param("day", today.plusDays(offset))
                    .update();
        }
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
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "Player",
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
