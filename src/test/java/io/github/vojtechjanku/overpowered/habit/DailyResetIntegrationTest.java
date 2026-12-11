package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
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
 * Story 3, the daily reset, with a clock the test moves. Scheduling is off: the test calls the
 * job itself, so nothing runs in the background halfway through. This class has its own Spring
 * context (another bean set), so its own Postgres container too.
 *
 * <pre>
 * Moment (UTC)        Prague (UTC+1)    New York (UTC-5)
 * Nov 23, 12:00       Nov 23, 13:00     Nov 23, 07:00     both register and pick
 * Nov 23, 23:30       Nov 24, 00:30     Nov 23, 18:30     the job runs
 * </pre>
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class DailyResetIntegrationTest {

    private static final Instant NOON = Instant.parse("2026-11-23T12:00:00Z");
    private static final Instant LATE = Instant.parse("2026-11-23T23:30:00Z");
    private static final LocalDate NOV_23 = LocalDate.parse("2026-11-23");
    private static final LocalDate NOV_24 = LocalDate.parse("2026-11-24");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    DailyResetJob job;

    @BeforeEach
    void backToNoon() {
        clock.set(NOON);
    }

    @Test
    void midnightInPragueClosesPraguesDayButNotNewYorks() throws Exception {
        var prague = newPlayerWithBothHabits("Europe/Prague");
        var newYork = newPlayerWithBothHabits("America/New_York");

        clock.set(LATE);
        job.resetUsers();

        assertPragueClosedAndNewYorkUntouched(userIdOf(prague), userIdOf(newYork));

        // The job runs every 15 minutes: a second run must change nothing.
        job.resetUsers();
        assertPragueClosedAndNewYorkUntouched(userIdOf(prague), userIdOf(newYork));
    }

    private void assertPragueClosedAndNewYorkUntouched(long prague, long newYork) {
        assertThat(count(prague, NOV_23, "FAILED")).isEqualTo(2);
        assertThat(count(prague, NOV_24, "OPEN")).isEqualTo(2);
        assertThat(auraEvents(prague, "MISSED_DAY")).containsExactly(-5);
        assertThat(auraEvents(prague, "PERFECT_DAY")).isEmpty();

        assertThat(count(newYork, NOV_23, "OPEN")).isEqualTo(2);
        assertThat(count(newYork, NOV_24, "OPEN")).isZero();
        assertThat(auraEvents(newYork, "MISSED_DAY")).isEmpty();
    }

    @Test
    void aPerfectDayPaysAuraOnce() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        for (long instanceId : todaysInstanceIds(player)) {
            tap(player, instanceId).andExpect(status().isOk());
        }

        clock.set(LATE);
        job.resetUsers();
        job.resetUsers();

        long userId = userIdOf(player);
        assertThat(count(userId, NOV_23, "DONE")).isEqualTo(2);
        assertThat(auraEvents(userId, "PERFECT_DAY")).containsExactly(10);
        assertThat(auraEvents(userId, "MISSED_DAY")).isEmpty();
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'AURA')].totalXp").value(10));
    }

    @Test
    void aPartlyDoneDayPaysNoAura() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        tap(player, todaysInstanceIds(player).getFirst()).andExpect(status().isOk());

        clock.set(LATE);
        job.resetUsers();

        long userId = userIdOf(player);
        assertThat(count(userId, NOV_23, "DONE")).isEqualTo(1);
        assertThat(count(userId, NOV_23, "FAILED")).isEqualTo(1);
        assertThat(auraEvents(userId, "PERFECT_DAY")).isEmpty();
        assertThat(auraEvents(userId, "MISSED_DAY")).isEmpty();
    }

    @Test
    void yesterdaysHabitCannotBeTappedAfterTheReset() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        long yesterdays = todaysInstanceIds(player).getFirst();

        clock.set(LATE);
        job.resetUsers();

        tap(player, yesterdays).andExpect(status().isConflict());
    }

    @Test
    void aNewPlayersTodayIsTheirLocalDay() throws Exception {
        // Nov 23, 12:00 UTC is already Nov 24, 01:00 in Auckland.
        long userId = userIdOf(newPlayerWithBothHabits("Pacific/Auckland"));

        assertThat(count(userId, NOV_24, "OPEN")).isEqualTo(2);
        assertThat(count(userId, NOV_23, "OPEN")).isZero();
    }

    @Test
    void theDayCapStartsAgainAtLocalMidnight() throws Exception {
        var player = newPlayer("Europe/Prague");

        run(player, "50").andExpect(status().isCreated());
        run(player, "1").andExpect(status().isBadRequest());

        clock.set(LATE); // 00:30 the next day in Prague
        run(player, "1").andExpect(status().isCreated());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private int count(long userId, LocalDate day, String status) {
        return jdbc.sql("""
                SELECT count(*) FROM habit_instance
                WHERE user_id = :userId AND period_start = :day AND status = :status
                """)
                .param("userId", userId)
                .param("day", day)
                .param("status", status)
                .query(Integer.class)
                .single();
    }

    /** The amounts of the player's AURA events from one source. */
    private List<Integer> auraEvents(long userId, String source) {
        return jdbc.sql("SELECT amount FROM xp_event WHERE user_id = :userId AND stat = 'AURA' AND source = :source")
                .param("userId", userId)
                .param("source", source)
                .query(Integer.class)
                .list();
    }

    private List<Long> todaysInstanceIds(MockHttpSession player) throws Exception {
        var result = mvc.perform(get("/api/habits").session(player)).andExpect(status().isOk()).andReturn();
        List<Number> ids = JsonPath.read(result.getResponse().getContentAsString(), "$[*].instanceId");
        return ids.stream().map(Number::longValue).toList();
    }

    private ResultActions tap(MockHttpSession player, long instanceId) throws Exception {
        return mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player).with(csrf()));
    }

    private ResultActions run(MockHttpSession player, String km) throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"activityTypeCode": "RUN", "amount": %s, "clientRequestId": "%s"}
                        """.formatted(km, UUID.randomUUID())));
    }

    /** A Bard in the given timezone who picked the whole pack: two habits, OPEN for their local today. */
    private MockHttpSession newPlayerWithBothHabits(String timezone) throws Exception {
        var player = newPlayer(timezone);
        mvc.perform(post("/api/me/starter-habits").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"titles": ["Write a poem", "Draw something"]}
                                """))
                .andExpect(status().isOk());
        return player;
    }

    private MockHttpSession newPlayer(String timezone) throws Exception {
        String username = "d" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "long enough", "displayName": "Player",
                                 "timezone": "%s", "classCode": "BARD"}
                                """.formatted(username, timezone)))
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
