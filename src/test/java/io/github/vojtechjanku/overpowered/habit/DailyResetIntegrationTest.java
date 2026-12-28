package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
 * Nov 23, 12:00       Nov 23, 13:00     Nov 23, 07:00     both register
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
        hasAura(prague, 50);
        hasAura(newYork, 50);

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
                .andExpect(jsonPath("$.aura").value(10));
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

    /** A tenth of what the player has when the day closes, so the more Aura, the more there is to lose. */
    @ParameterizedTest
    @CsvSource({"1000, -100", "300, -30", "101, -11", "1, -1", "0, 0", "-10, 0"})
    void aFallCostsATenthOfTheAuraRoundedUp(int aura, int cost) throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        hasAura(player, aura);

        clock.set(LATE);
        job.resetUsers();
        // Run again, it doesn't take a tenth of what is left.
        job.resetUsers();

        assertThat(auraEvents(userIdOf(player), "MISSED_DAY")).containsExactly(cost);
    }

    @Test
    void twoWeeksAwayAreOneFall() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        hasAura(player, 50);
        for (int day = 1; day <= 14; day++) {
            clock.set(NOON.plus(Duration.ofDays(day)));
            job.resetUsers();
        }

        long userId = userIdOf(player);
        assertThat(count(userId, NOV_23.plusDays(13), "FAILED")).isEqualTo(2);
        assertThat(auraEvents(userId, "MISSED_DAY")).containsExactly(-5);
        // Back after two weeks, the player can still reflect on it.
        mvc.perform(get("/api/monastery").session(player))
                .andExpect(jsonPath("$.fallenDay").value("2026-11-23"));
    }

    @Test
    void aDayMissedAfterAHabitDoneIsANewFall() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        hasAura(player, 50);
        clock.set(NOON.plus(Duration.ofDays(1)));
        job.resetUsers();
        tap(player, todaysInstanceIds(player).getFirst()).andExpect(status().isOk());

        clock.set(NOON.plus(Duration.ofDays(2)));
        job.resetUsers();
        assertThat(auraEvents(userIdOf(player), "MISSED_DAY")).containsExactly(-5);

        clock.set(NOON.plus(Duration.ofDays(3)));
        job.resetUsers();
        assertThat(auraEvents(userIdOf(player), "MISSED_DAY")).containsExactly(-5, -5);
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
    void theQuestPayLimitStartsAgainAtLocalMidnight() throws Exception {
        var player = newPlayer("Europe/Prague");
        for (int i = 0; i < 10; i++) {
            doQuest(player).andExpect(jsonPath("$.reward.xp[0].amount").value(10));
        }
        doQuest(player).andExpect(jsonPath("$.reward.xp").isEmpty());

        clock.set(LATE); // 00:30 the next day in Prague
        doQuest(player).andExpect(jsonPath("$.reward.xp[0].amount").value(10));
    }

    @Test
    void theMissionIsOnePerLocalDay() throws Exception {
        var player = newPlayer("Europe/Prague");
        String nov23 = missionText(player);
        completeMission(player).andExpect(jsonPath("$.mission.day").value("2026-11-23"));
        completeMission(player).andExpect(jsonPath("$.mission.done").value(true));

        clock.set(LATE);
        mvc.perform(get("/api/missions/today").session(player))
                .andExpect(jsonPath("$.day").value("2026-11-24"))
                .andExpect(jsonPath("$.done").value(false));
        completeMission(player).andExpect(jsonPath("$.reward.aura").value(3));

        assertThat(auraEvents(userIdOf(player), "MISSION")).containsExactly(3, 3);
        assertThat(missionText(player)).isNotEqualTo(nov23);
    }

    // --- A day that ends later ------------------------------------------------------------------

    @Test
    void aDayThatEndsAtThreeIsOpenUntilThree() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        endDayAt(player, 3, "Europe/Prague").andExpect(status().isOk()).andExpect(jsonPath("$.dayEndsAt").value(3));
        clock.set(at(24, 12, 0));
        job.resetUsers();
        for (long instanceId : todaysInstanceIds(player)) {
            tap(player, instanceId).andExpect(status().isOk());
        }
        doQuest(player);

        clock.set(at(25, 2, 45));
        job.resetUsers();

        // Still the 24th: its habits and the finished quest are on the lists, and its mission can be done.
        long userId = userIdOf(player);
        assertThat(count(userId, NOV_24, "DONE")).isEqualTo(2);
        assertThat(count(userId, NOV_24.plusDays(1), "OPEN")).isZero();
        assertThat(auraEvents(userId, "PERFECT_DAY")).isEmpty();
        mvc.perform(get("/api/me/quests").session(player)).andExpect(jsonPath("$[?(@.status == 'DONE')]").isNotEmpty());
        completeMission(player).andExpect(jsonPath("$.mission.day").value("2026-11-24"));

        clock.set(at(25, 3, 0));
        job.resetUsers();

        assertThat(auraEvents(userId, "PERFECT_DAY")).containsExactly(10);
        assertThat(count(userId, NOV_24.plusDays(1), "OPEN")).isEqualTo(2);
        mvc.perform(get("/api/me/quests").session(player)).andExpect(jsonPath("$[?(@.status == 'DONE')]").isEmpty());
    }

    @Test
    void aDayThatEndsAtTenInTheEveningIsClosedThen() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        endDayAt(player, -2, "Europe/Prague").andExpect(status().isOk()).andExpect(jsonPath("$.dayEndsAt").value(-2));
        clock.set(at(24, 12, 0));
        job.resetUsers();
        for (long instanceId : todaysInstanceIds(player)) {
            tap(player, instanceId).andExpect(status().isOk());
        }

        long userId = userIdOf(player);
        clock.set(at(24, 21, 45));
        job.resetUsers();
        assertThat(auraEvents(userId, "PERFECT_DAY")).isEmpty();

        clock.set(at(24, 22, 0));
        job.resetUsers();
        assertThat(auraEvents(userId, "PERFECT_DAY")).containsExactly(10);
        assertThat(count(userId, NOV_24.plusDays(1), "OPEN")).isEqualTo(2);
        completeMission(player).andExpect(jsonPath("$.mission.day").value("2026-11-25"));
    }

    @Test
    void aLaterEndDoesNotSaveADayThatIsOver() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        hasAura(player, 50);
        long yesterdays = todaysInstanceIds(player).getFirst();

        // Half an hour after midnight, before the job has closed the day.
        clock.set(LATE);
        endDayAt(player, 4, "Europe/Prague").andExpect(status().isOk());
        tap(player, yesterdays).andExpect(status().isConflict());
        endDayAt(player, 0, "America/New_York").andExpect(status().isOk());
        tap(player, yesterdays).andExpect(status().isConflict());

        job.resetUsers();
        assertThat(auraEvents(userIdOf(player), "MISSED_DAY")).containsExactly(-5);
    }

    @Test
    void onlyFullHoursOfTheNightAndRealTimeZones() throws Exception {
        var player = newPlayer("Europe/Prague");
        for (int hour : new int[] {-3, 5}) {
            endDayAt(player, hour, "Europe/Prague").andExpect(status().isBadRequest());
        }
        endDayAt(player, 3, "+02:00").andExpect(status().isBadRequest());
        endDayAt(player, 3, "").andExpect(status().isBadRequest());
        mvc.perform(get("/api/me").session(player)).andExpect(jsonPath("$.dayEndsAt").value(0))
                .andExpect(jsonPath("$.timezone").value("Europe/Prague"));

        endDayAt(player, 2, "Asia/Tokyo").andExpect(status().isOk());
        mvc.perform(get("/api/me").session(player)).andExpect(jsonPath("$.dayEndsAt").value(2))
                .andExpect(jsonPath("$.timezone").value("Asia/Tokyo"));
    }

    @Test
    void moraleCountsYesterdayByEachMembersOwnDay() throws Exception {
        var player = newPlayerWithBothHabits("Europe/Prague");
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'CHA', 170, 'STREAK', DATE '2026-11-20', now())
                """).param("userId", userIdOf(player)).update();
        endDayAt(player, 3, "Europe/Prague");
        var guild = mvc.perform(post("/api/guilds").session(player).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Night owls"}
                        """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String raid = "/api/guilds/%s/raid".formatted(JsonPath.<Number>read(guild, "$.id"));
        clock.set(at(24, 12, 0));
        doQuest(player);

        // At one in the morning the 24th is still today; from three on it is yesterday.
        clock.set(at(25, 1, 0));
        mvc.perform(get(raid).session(player)).andExpect(jsonPath("$.morale").isEmpty());
        clock.set(at(25, 3, 0));
        mvc.perform(get(raid).session(player)).andExpect(jsonPath("$.morale.members").value(1));
    }

    private static Instant at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute).atZone(ZoneId.of("Europe/Prague")).toInstant();
    }

    private ResultActions endDayAt(MockHttpSession player, int hour, String timezone) throws Exception {
        return mvc.perform(put("/api/me/day").session(player).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"endsAt": %d, "timezone": "%s"}
                        """.formatted(hour, timezone)));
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

    /** Creates an EASY quest and completes it at once. */
    private ResultActions doQuest(MockHttpSession player) throws Exception {
        var created = mvc.perform(post("/api/me/quests").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "difficulty": "EASY"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");
        return mvc.perform(post("/api/me/quests/{id}/complete", id.longValue()).session(player).with(csrf()))
                .andExpect(status().isOk());
    }

    private ResultActions completeMission(MockHttpSession player) throws Exception {
        return mvc.perform(post("/api/missions/today/complete").session(player).with(csrf()))
                .andExpect(status().isOk());
    }

    private String missionText(MockHttpSession player) throws Exception {
        var today = mvc.perform(get("/api/missions/today").session(player)).andReturn();
        return JsonPath.read(today.getResponse().getContentAsString(), "$.text");
    }

    /** A Bard in the given timezone: registration gives two habits, OPEN for their local today. */
    private void hasAura(MockHttpSession player, int amount) {
        new TestPlayers(mvc, jdbc).hasAura(new TestPlayers.Player(userIdOf(player), player), amount);
    }

    private MockHttpSession newPlayerWithBothHabits(String timezone) throws Exception {
        return newPlayer(timezone);
    }

    private MockHttpSession newPlayer(String timezone) throws Exception {
        String username = "d" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "Player",
                                 "timezone": "%2$s", "classCode": "BARD"}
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
