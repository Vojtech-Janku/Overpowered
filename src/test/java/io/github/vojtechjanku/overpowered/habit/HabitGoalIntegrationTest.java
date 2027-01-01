package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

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
 * Habits with a goal of so many times a week or a month, with a clock the test moves. Scheduling
 * is off: the test calls the daily reset itself. Dates are 2026; Prague is UTC+1 in winter.
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class HabitGoalIntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final LocalDate NOV_23 = LocalDate.parse("2026-11-23"); // a Monday
    private static final LocalDate NOV_24 = LocalDate.parse("2026-11-24"); // a Tuesday
    private static final LocalDate NOV_30 = LocalDate.parse("2026-11-30"); // a Monday
    private static final LocalDate DEC_1 = LocalDate.parse("2026-12-01"); // a Tuesday
    private static final LocalDate DEC_6 = LocalDate.parse("2026-12-06"); // a Sunday
    private static final LocalDate DEC_7 = LocalDate.parse("2026-12-07"); // a Monday
    private static final LocalDate DEC_13 = LocalDate.parse("2026-12-13"); // a Sunday
    private static final LocalDate DEC_14 = LocalDate.parse("2026-12-14"); // a Monday
    private static final LocalDate DEC_15 = LocalDate.parse("2026-12-15"); // a Tuesday
    private static final LocalDate DEC_16 = LocalDate.parse("2026-12-16"); // a Wednesday

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    DailyResetJob job;

    @Test
    void aHabitCanHaveAGoalInsteadOfDays() throws Exception {
        on(DEC_16);
        Player p = player();

        create(p, """
                {"title": "Cello", "difficulty": "EASY", "goal": {"times": 3, "per": "WEEK"}}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.goal.times").value(3))
                .andExpect(jsonPath("$.goal.per").value("WEEK"))
                .andExpect(jsonPath("$.days", empty()));

        String today = mvc.perform(get("/api/habits").session(p.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(today, "$[?(@.title == 'Cello')].status")).containsExactly("OPEN");

        dayHabit(p, "Stretch");
        String all = mvc.perform(get("/api/me/habits").session(p.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Integer>>read(all, "$[?(@.title == 'Cello')].goal.times")).containsExactly(3);
        assertThat(JsonPath.<List<String>>read(all, "$[?(@.title == 'Cello')].goal.per")).containsExactly("WEEK");
        // A habit on days has a goal key, and it is null.
        assertThat(JsonPath.<List<Object>>read(all, "$[?(@.title == 'Stretch')].goal")).containsExactly((Object) null);
    }

    @Test
    void aGoalIsOneToNineHundredNinetyNineTimesAWeekOrAMonth() throws Exception {
        on(DEC_16);
        Player p = player();

        create(p, goalJson("A", 0, "WEEK")).andExpect(status().isBadRequest());
        create(p, goalJson("B", 1000, "WEEK")).andExpect(status().isBadRequest());
        create(p, goalJson("C", 999, "WEEK")).andExpect(status().isCreated());
        create(p, goalJson("D", 1000, "MONTH")).andExpect(status().isBadRequest());
        create(p, goalJson("E", 999, "MONTH")).andExpect(status().isCreated());
        create(p, goalJson("F", 3, "YEAR")).andExpect(status().isBadRequest());
        create(p, """
                {"title": "G", "difficulty": "EASY", "goal": {"per": "WEEK"}}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void aGoalAndDaysTogetherAreRefused() throws Exception {
        on(DEC_16);
        Player p = player();
        String both = """
                {"title": "Both", "difficulty": "EASY", "goal": {"times": 3, "per": "WEEK"}, "days": ["MONDAY"]}
                """;
        create(p, both).andExpect(status().isBadRequest());

        long id = dayHabit(p, "Plain");
        mvc.perform(put("/api/me/habits/{id}", id).session(p.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(both))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anEditSwitchesBetweenDaysAndAGoal() throws Exception {
        on(DEC_16);
        Player p = player();
        long id = create(p, """
                {"title": "Stretch", "difficulty": "EASY", "days": ["MONDAY"]}
                """)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()
                .transform(body -> ((Number) JsonPath.read(body, "$.id")).longValue());
        assertThat(onTodaysList(p, id)).isFalse();

        edit(p, id, """
                {"title": "Stretch", "difficulty": "EASY", "goal": {"times": 2, "per": "WEEK"}}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goal.times").value(2));
        assertThat(onTodaysList(p, id)).isTrue();

        edit(p, id, """
                {"title": "Stretch", "difficulty": "EASY", "days": ["MONDAY"]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goal").value(nullValue()))
                .andExpect(jsonPath("$.days[0]").value("MONDAY"));
        assertThat(onTodaysList(p, id)).isFalse();
    }

    @Test
    void aTickShowsProgressInTheWeek() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");

        tick(p, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.habit.progress").value(1))
                .andExpect(jsonPath("$.habit.goalMet").value(false))
                .andExpect(jsonPath("$.reward.aura").value(0));
    }

    @Test
    void theTickThatMeetsTheGoalPaysAuraOnce() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 2, "WEEK");
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(0));

        on(DEC_15);
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(10))
                .andExpect(jsonPath("$.habit.goalMet").value(true))
                .andExpect(jsonPath("$.habit.progress").value(2));

        on(DEC_16);
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(0))
                .andExpect(jsonPath("$.habit.progress").value(3))
                .andExpect(jsonPath("$.habit.goalMet").value(true));
        assertThat(auraFrom(p, "HABIT_GOAL")).isEqualTo(10);
    }

    @Test
    void aRepeatedTickReturnsTheSameAura() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        Number instanceId = today(p, id).read("$.instanceId");

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/habits/{id}/complete", instanceId.longValue()).session(p.session()).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reward.aura").value(10));
        }
        assertThat(auraFrom(p, "HABIT_GOAL")).isEqualTo(10);
    }

    @Test
    void aWeekRunsMondayToSunday() throws Exception {
        on(DEC_13);
        Player p = player();
        long id = goalHabit(p, "Cello", 2, "WEEK");
        tick(p, id).andExpect(status().isOk());

        on(DEC_14);
        tick(p, id).andExpect(jsonPath("$.habit.progress").value(1))
                .andExpect(jsonPath("$.reward.aura").value(0));
    }

    @Test
    void aMonthGoalCountsTheCalendarMonth() throws Exception {
        on(NOV_30);
        Player p = player();
        long id = goalHabit(p, "Cello", 2, "MONTH");
        tick(p, id).andExpect(status().isOk());

        on(DEC_1);
        tick(p, id).andExpect(jsonPath("$.habit.progress").value(1))
                .andExpect(jsonPath("$.reward.aura").value(0));

        on(DEC_6);
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(10))
                .andExpect(jsonPath("$.habit.progress").value(2));
    }

    @Test
    void twoGoalHabitsMeetTheirGoalsInTheSameWeek() throws Exception {
        on(DEC_14);
        Player p = player();
        long cello = goalHabit(p, "Cello", 1, "WEEK");
        long piano = goalHabit(p, "Piano", 1, "WEEK");

        tick(p, cello).andExpect(jsonPath("$.reward.aura").value(10));
        tick(p, piano).andExpect(jsonPath("$.reward.aura").value(10));
        assertThat(auraFrom(p, "HABIT_GOAL")).isEqualTo(20);
    }

    @Test
    void aTickPastThePayLimitStillMeetsTheGoal() throws Exception {
        on(DEC_14);
        Player p = player();
        long first = 0;
        for (int i = 1; i <= 10; i++) {
            long id = dayHabit(p, "H" + i);
            if (i == 1) {
                first = id;
            }
            tick(p, id).andExpect(status().isOk());
        }
        // Frees a slot for the goal habit; the day's ten paid ticks stay counted.
        mvc.perform(delete("/api/me/habits/{id}", first).session(p.session()).with(csrf()))
                .andExpect(status().isNoContent());
        long cello = goalHabit(p, "Cello", 1, "WEEK");

        tick(p, cello).andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.xp", empty()))
                .andExpect(jsonPath("$.reward.aura").value(10))
                .andExpect(jsonPath("$.habit.goalMet").value(true));
    }

    @Test
    void changingTheGoalNeverPaysByItself() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        tick(p, id).andExpect(status().isOk());

        on(DEC_15);
        tick(p, id).andExpect(status().isOk());
        edit(p, id, goalJson("Cello", 2, "WEEK")).andExpect(status().isOk());
        assertThat(auraFrom(p, "HABIT_GOAL")).isZero();
        assertThat(today(p, id).<Boolean>read("$.goalMet")).isFalse();

        on(DEC_16);
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(10));
    }

    @Test
    void switchingAWeekGoalToAMonthGoalCanPayForTheMonth() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(10));

        on(DEC_15);
        edit(p, id, goalJson("Cello", 1, "MONTH")).andExpect(status().isOk());
        tick(p, id).andExpect(jsonPath("$.reward.aura").value(10));
        assertThat(auraFrom(p, "HABIT_GOAL")).isEqualTo(20);
    }

    @Test
    void anUntickedGoalDayIsSkippedNotFailed() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        on(DEC_15);

        assertThat(instanceStatus(p, id, DEC_14)).isEqualTo("SKIPPED");
        assertThat(instanceStatus(p, id, DEC_15)).isEqualTo("OPEN");
    }

    @Test
    void aGoalTickNeitherMakesNorSpoilsAPerfectDay() throws Exception {
        on(DEC_14);
        Player a = player();
        long aDay = dayHabit(a, "Stretch");
        goalHabit(a, "Cello", 3, "WEEK");
        Player b = player();
        long bGoal = goalHabit(b, "Cello", 3, "WEEK");
        tick(a, aDay).andExpect(status().isOk());
        tick(b, bGoal).andExpect(status().isOk());
        on(DEC_15);

        assertThat(eventsFor(a, "PERFECT_DAY", DEC_14)).isEqualTo(1);
        assertThat(eventsFor(b, "PERFECT_DAY", DEC_14)).isZero();
        assertThat(eventsFor(b, "MISSED_DAY", DEC_14)).isZero();
    }

    @Test
    void aGoalTickSavesADayFromAFall() throws Exception {
        on(DEC_14);
        Player a = player();
        dayHabit(a, "Stretch");
        long aGoal = goalHabit(a, "Cello", 3, "WEEK");
        Player b = player();
        dayHabit(b, "Stretch");
        goalHabit(b, "Cello", 3, "WEEK");
        tick(a, aGoal).andExpect(status().isOk());
        on(DEC_15);

        assertThat(eventsFor(a, "MISSED_DAY", DEC_14)).isZero();
        assertThat(eventsFor(b, "MISSED_DAY", DEC_14)).isEqualTo(1);
    }

    @Test
    void aSkippedDayCannotBeTicked() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        Number oldInstance = today(p, id).read("$.instanceId");
        on(DEC_15);

        mvc.perform(post("/api/habits/{id}/complete", oldInstance.longValue())
                        .session(p.session()).with(csrf()))
                .andExpect(status().isConflict());
        int activities = jdbc.sql("SELECT COUNT(*) FROM activity WHERE habit_instance_id = :id")
                .param("id", oldInstance.longValue()).query(Integer.class).single();
        assertThat(activities).isZero();
    }

    @Test
    void aMissedGoalCostsNothing() throws Exception {
        on(DEC_7);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(DEC_14);
        on(DEC_15);

        int negative = jdbc.sql("SELECT COUNT(*) FROM xp_event WHERE user_id = :u AND amount < 0")
                .param("u", p.id()).query(Integer.class).single();
        assertThat(negative).isZero();
        assertThat(eventsFor(p, "MISSED_DAY", DEC_14)).isZero();
        int met = jdbc.sql("SELECT COUNT(*) FROM habit_goal_met WHERE habit_id = :id")
                .param("id", id).query(Integer.class).single();
        assertThat(met).isZero();
    }

    @Test
    void switchingAGoalHabitToDaysNextDayDoesNotMakeYesterdayPerfect() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(DEC_15);
        assertThat(eventsFor(p, "PERFECT_DAY", DEC_14)).isZero();

        edit(p, id, """
                {"title": "Cello", "difficulty": "EASY"}
                """).andExpect(status().isOk());
        job.resetUsers();

        assertThat(eventsFor(p, "PERFECT_DAY", DEC_14)).isZero();
    }

    @Test
    void switchingADayHabitToAGoalNextDayDoesNotMakeYesterdayPerfect() throws Exception {
        on(DEC_14);
        Player p = player();
        long stretch = dayHabit(p, "Stretch");
        long read = dayHabit(p, "Read");
        tick(p, stretch).andExpect(status().isOk());
        on(DEC_15);

        edit(p, read, goalJson("Read", 3, "WEEK")).andExpect(status().isOk());
        job.resetUsers();

        assertThat(eventsFor(p, "PERFECT_DAY", DEC_14)).isZero();
        assertThat(eventsFor(p, "MISSED_DAY", DEC_14)).isZero();
    }

    @Test
    void switchingAGoalHabitToDaysAfterMidnightDoesNotFailYesterday() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        // Past midnight, before the first reset of the new day has run.
        clock.set(DEC_15.atTime(0, 5).atZone(PRAGUE).toInstant());

        edit(p, id, """
                {"title": "Cello", "difficulty": "EASY"}
                """).andExpect(status().isOk());
        job.resetUsers();

        assertThat(instanceStatus(p, id, DEC_14)).isEqualTo("SKIPPED");
        assertThat(eventsFor(p, "MISSED_DAY", DEC_14)).isZero();
    }

    // Each test has a week with more than one tick or a week with none, so a count of days and a
    // count of weeks differ.
    @Test
    void aGoalStreakCountsMetWeeksInARow() throws Exception {
        on(NOV_23);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(NOV_24);
        tick(p, id).andExpect(status().isOk());
        on(NOV_30);
        tick(p, id).andExpect(status().isOk());
        on(DEC_7);
        tick(p, id).andExpect(status().isOk());
        on(DEC_14);

        assertThat((Integer) today(p, id).read("$.streak")).isEqualTo(3);
    }

    @Test
    void theCurrentWeekCountsOnceMet() throws Exception {
        on(NOV_23);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(NOV_24);
        tick(p, id).andExpect(status().isOk());
        on(NOV_30);
        tick(p, id).andExpect(status().isOk());
        on(DEC_7);
        tick(p, id).andExpect(status().isOk());
        on(DEC_14);
        tick(p, id).andExpect(status().isOk());

        assertThat((Integer) today(p, id).read("$.streak")).isEqualTo(4);
    }

    @Test
    void aMissedWeekEndsTheStreak() throws Exception {
        on(NOV_30);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(DEC_7);
        on(DEC_14);

        assertThat((Integer) today(p, id).read("$.streak")).isZero();
    }

    @Test
    void aWeekSwitchedOffNeitherCountsNorBreaks() throws Exception {
        on(NOV_30);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(DEC_1);
        tick(p, id).andExpect(status().isOk());
        setActive(p, id, false);
        on(DEC_7);
        on(DEC_14);
        setActive(p, id, true);
        tick(p, id).andExpect(status().isOk());

        assertThat((Integer) today(p, id).read("$.streak")).isEqualTo(2);
    }

    @Test
    void switchingBetweenWeekAndMonthStartsTheStreakAgain() throws Exception {
        on(NOV_23);
        Player p = player();
        long id = goalHabit(p, "Cello", 1, "WEEK");
        tick(p, id).andExpect(status().isOk());
        on(NOV_30);
        tick(p, id).andExpect(status().isOk());
        on(DEC_7);
        edit(p, id, goalJson("Cello", 1, "MONTH")).andExpect(status().isOk());

        assertThat((Integer) today(p, id).read("$.streak")).isZero();
    }

    // --- taps: a goal habit counts every tap, each with its own tapId ---------------------

    @Test
    void everyTapCountsAndPays() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");

        for (int i = 0; i < 3; i++) {
            tap(p, id, UUID.randomUUID()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.reward.xp", not(empty())))
                    .andExpect(jsonPath("$.reward.gold").value(greaterThan(0)))
                    .andExpect(jsonPath("$.habit.tapsToday").value(i + 1));
        }

        DocumentContext cello = today(p, id);
        assertThat(cello.<Integer>read("$.tapsToday")).isEqualTo(3);
        assertThat(cello.<Integer>read("$.progress")).isEqualTo(3);
        assertThat(cello.<Boolean>read("$.goalMet")).isTrue();
        assertThat(auraFrom(p, "HABIT_GOAL")).isEqualTo(10);
    }

    @Test
    void aRepeatedTapIdCountsOnce() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        UUID tapId = UUID.randomUUID();

        String first = tap(p, id, tapId).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String again = tap(p, id, tapId).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<Object>read(again, "$.reward")).isEqualTo(JsonPath.read(first, "$.reward"));
        assertThat(today(p, id).<Integer>read("$.tapsToday")).isEqualTo(1);
    }

    @Test
    void tapsCountTowardsTheTenPaidHabits() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 7, "WEEK");

        for (int i = 0; i < 10; i++) {
            tap(p, id, UUID.randomUUID()).andExpect(jsonPath("$.reward.xp", not(empty())));
        }
        tap(p, id, UUID.randomUUID()).andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.xp", empty()))
                .andExpect(jsonPath("$.reward.gold").value(0));

        assertThat(today(p, id).<Integer>read("$.tapsToday")).isEqualTo(11);
    }

    @Test
    void aTapWithoutATapIdTicksOnce() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");

        tick(p, id).andExpect(status().isOk());
        tick(p, id).andExpect(status().isOk());

        assertThat(today(p, id).<Integer>read("$.tapsToday")).isEqualTo(1);
        assertThat(today(p, id).<Integer>read("$.progress")).isEqualTo(1);
    }

    @Test
    void aDayHabitIgnoresTheTapId() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = dayHabit(p, "Stretch");

        tap(p, id, UUID.randomUUID()).andExpect(status().isOk());
        tap(p, id, UUID.randomUUID()).andExpect(status().isOk());

        assertThat(today(p, id).<String>read("$.status")).isEqualTo("DONE");
        assertThat(jdbc.sql("SELECT COUNT(*) FROM gold_event WHERE user_id = :u").param("u", p.id())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void yesterdaysGoalItemRefusesATap() throws Exception {
        on(DEC_14);
        Player p = player();
        long id = goalHabit(p, "Cello", 3, "WEEK");
        Number yesterdays = today(p, id).read("$.instanceId");
        tap(p, id, UUID.randomUUID()).andExpect(status().isOk());

        on(DEC_15);
        mvc.perform(post("/api/habits/{id}/complete", yesterdays.longValue()).session(p.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(tapBody(UUID.randomUUID())))
                .andExpect(status().isConflict());
        assertThat(jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :u").param("u", p.id())
                .query(Integer.class).single()).isEqualTo(1);
    }

    // --- helpers ---------------------------------------------------------------------------

    /** A goal's streak is in weeks; for the hit it counts the times: two weeks of 2 are 4. */
    @Test
    void aGoalsStreakHitsHarderForEveryTimeInIt() throws Exception {
        var p = player();
        new TestPlayers(mvc, jdbc).newGuild(p);
        on(NOV_23);
        long habit = goalHabit(p, "Cello", 2, "WEEK");
        for (LocalDate day : List.of(NOV_23, NOV_24, NOV_30, DEC_1)) {
            on(day);
            tap(p, habit, UUID.randomUUID()).andExpect(jsonPath("$.reward.streakDamage").value(day.isBefore(NOV_30) ? 0 : 2));
        }
        on(DEC_7);
        tap(p, habit, UUID.randomUUID()).andExpect(jsonPath("$.reward.streakDamage").value(4));
    }

    private Player player() throws Exception {
        Player p = new TestPlayers(mvc, jdbc).register("BARD", "Europe/Prague");
        String body = mvc.perform(get("/api/me/habits").session(p.session()))
                .andReturn().getResponse().getContentAsString();
        for (Number id : JsonPath.<List<Number>>read(body, "$[*].id")) {
            mvc.perform(delete("/api/me/habits/{id}", id.longValue()).session(p.session()).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        return p;
    }

    /** Moves the clock to noon of that day in Prague and runs the reset, as the job would. */
    private void on(LocalDate day) {
        clock.set(day.atTime(12, 0).atZone(PRAGUE).toInstant());
        job.resetUsers();
    }

    private ResultActions create(Player p, String json) throws Exception {
        return mvc.perform(post("/api/me/habits").session(p.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions edit(Player p, long id, String json) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}", id).session(p.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String goalJson(String title, int times, String per) {
        return """
                {"title": "%s", "difficulty": "EASY", "goal": {"times": %d, "per": "%s"}}
                """.formatted(title, times, per);
    }

    private long goalHabit(Player p, String title, int times, String per) throws Exception {
        return idOf(create(p, goalJson(title, times, per)).andExpect(status().isCreated()));
    }

    private long dayHabit(Player p, String title) throws Exception {
        return idOf(create(p, """
                {"title": "%s", "difficulty": "EASY"}
                """.formatted(title)).andExpect(status().isCreated()));
    }

    private static long idOf(ResultActions created) throws Exception {
        Number id = JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private boolean onTodaysList(Player p, long habitId) throws Exception {
        String body = mvc.perform(get("/api/habits").session(p.session()))
                .andReturn().getResponse().getContentAsString();
        return !JsonPath.<List<Object>>read(body, "$[?(@.habitId == " + habitId + ")]").isEmpty();
    }

    private void setActive(Player p, long id, boolean active) throws Exception {
        mvc.perform(patch("/api/me/habits/{id}", id).session(p.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\": " + active + "}"))
                .andExpect(status().is2xxSuccessful());
    }

    private String instanceStatus(Player p, long habitId, LocalDate day) {
        return jdbc.sql("SELECT status FROM habit_instance WHERE habit_id = :h AND period_start = :d")
                .param("h", habitId).param("d", day).query(String.class).single();
    }

    private int eventsFor(Player p, String source, LocalDate day) {
        return jdbc.sql("SELECT COUNT(*) FROM xp_event WHERE user_id = :u AND source = :s AND period_start = :d")
                .param("u", p.id()).param("s", source).param("d", day).query(Integer.class).single();
    }

    /** The item of today's list for that habit. */
    private DocumentContext today(Player p, long habitId) throws Exception {
        String body = mvc.perform(get("/api/habits").session(p.session()))
                .andReturn().getResponse().getContentAsString();
        List<Object> items = JsonPath.read(body, "$[?(@.habitId == " + habitId + ")]");
        return JsonPath.parse(items.getFirst());
    }

    /** Ticks the habit's item of today's list. */
    private ResultActions tick(Player p, long habitId) throws Exception {
        Number instanceId = today(p, habitId).read("$.instanceId");
        return mvc.perform(post("/api/habits/{id}/complete", instanceId.longValue())
                .session(p.session()).with(csrf()));
    }

    /** Taps the habit's item of today's list, as the Dungeon does: with a tapId of its own. */
    private ResultActions tap(Player p, long habitId, UUID tapId) throws Exception {
        Number instanceId = today(p, habitId).read("$.instanceId");
        return mvc.perform(post("/api/habits/{id}/complete", instanceId.longValue())
                .session(p.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(tapBody(tapId)));
    }

    private static String tapBody(UUID tapId) {
        return "{\"tapId\": \"" + tapId + "\"}";
    }

    private int auraFrom(Player p, String source) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(amount), 0) FROM xp_event
                WHERE user_id = :userId AND stat = 'AURA' AND source = :source
                """)
                .param("userId", p.id())
                .param("source", source)
                .query(Integer.class)
                .single();
    }
}
