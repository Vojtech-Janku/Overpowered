package io.github.vojtechjanku.overpowered.quest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.habit.HabitService;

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
 * A habit in a questline: a repeating task that lasts as long as the goal does. It stays an
 * ordinary habit on the day's list; the questline counts it, and switches it off when it ends.
 * The test moves the clock and runs the jobs itself, always at noon in Prague.
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class QuestlineHabitIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    HabitService habits;

    @Autowired
    QuestlineDeadlineJob deadlines;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        clock.set(MONDAY.atTime(12, 0).atZone(ZoneId.of("Europe/Prague")).toInstant());
        players = new TestPlayers(mvc, jdbc);
    }

    /** A questline may be nothing but a habit: done at least once, it can be finished. */
    @Test
    void aHabitIsCountedInItsQuestlineAndSwitchedOffWhenThatIsFinished() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY.plusDays(7));
        long run = habit(player, "Run 5 km");

        join(player, run, race).andExpect(status().isNoContent());
        questlines(player)
                .andExpect(jsonPath("$[0].habits[*].title", contains("Run 5 km")))
                .andExpect(jsonPath("$[0].habits[0].days.length()").value(7))
                .andExpect(jsonPath("$[0].habits[0].active").value(true))
                .andExpect(jsonPath("$[0].habits[0].timesDone").value(0));
        finish(player, race).andExpect(status().isConflict());

        // It is done where habits are done, and pays as before.
        tick(player, run).andExpect(status().isOk());
        on(player, MONDAY.plusDays(1));
        tick(player, run).andExpect(status().isOk());
        on(player, MONDAY.plusDays(2));
        questlines(player).andExpect(jsonPath("$[0].habits[0].timesDone").value(2));

        // Finished before today's was done: it doesn't stay behind to be missed.
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
        finish(player, race).andExpect(status().isOk()).andExpect(jsonPath("$.reward.aura").value(10));
        assertThat(todaysHabits(player)).isEmpty();
        assertThat(isOn(player, run)).isFalse();
        on(player, MONDAY.plusDays(3));
        assertThat(todaysHabits(player)).isEmpty();
        assertThat(aura(player, "MISSED_DAY")).isZero();

        // The player goes on with it: switched on, it is a habit like any other.
        setActive(player, run, true);
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
        on(player, MONDAY.plusDays(30));
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
    }

    /** Done today already, it still leaves today's list with its questline; the day keeps counting it. */
    @Test
    void aHabitDoneTodayLeavesTheListWhenItsQuestlineIsFinished() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY.plusDays(7));
        long run = habit(player, "Run 5 km");
        join(player, run, race);
        on(player, MONDAY.plusDays(1));
        tick(player, run).andExpect(status().isOk());
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");

        finish(player, race).andExpect(status().isOk());
        assertThat(todaysHabits(player)).isEmpty();
        on(player, MONDAY.plusDays(2));
        assertThat(aura(player, "PERFECT_DAY")).isEqualTo(10);
    }

    /** The deadline is the habit's last day, also while the questline waits for its answer. */
    @Test
    void theDeadlineIsTheHabitsLastDay() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY.plusDays(1));
        long run = habit(player, "Run 5 km");
        join(player, run, race);
        tick(player, run);

        on(player, MONDAY.plusDays(1));
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
        on(player, MONDAY.plusDays(2));
        assertThat(todaysHabits(player)).isEmpty();
        assertThat(isOn(player, run)).isFalse();
        // The last day counted like any other: it was missed.
        assertThat(aura(player, "MISSED_DAY")).isEqualTo(-5);
        questlines(player)
                .andExpect(jsonPath("$[0].habits[0].active").value(false))
                .andExpect(jsonPath("$[0].habits[0].timesDone").value(1));

        on(player, MONDAY.plusDays(3));
        assertThat(aura(player, "MISSED_DAY")).isEqualTo(-5);
        mvc.perform(post("/api/me/questlines/{id}/fail", race).session(player.session()).with(csrf()))
                .andExpect(status().isOk());
        assertThat(isOn(player, run)).isFalse();
    }

    /** Switched back on while the questline still waits for its answer, the habit has left it. */
    @Test
    void aHabitSwitchedOnAgainAfterTheDeadlineLeavesTheQuestline() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY);
        long run = habit(player, "Run 5 km");
        join(player, run, race);
        on(player, MONDAY.plusDays(1));

        setActive(player, run, true);
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
        questlines(player).andExpect(jsonPath("$[0].habits", empty()));

        // The questline fails on its own a week later, and the habit goes on.
        on(player, MONDAY.plusDays(8));
        deadlines.failUnanswered();
        questlines(player).andExpect(jsonPath("$", empty()));
        on(player, MONDAY.plusDays(9));
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
    }

    @Test
    void takenOutOrItsQuestlineDroppedTheHabitGoesOn() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY.plusDays(1));
        long run = habit(player, "Run 5 km");

        join(player, run, race);
        leave(player, run).andExpect(status().isNoContent());
        questlines(player).andExpect(jsonPath("$[0].habits", empty()));

        join(player, run, race);
        mvc.perform(delete("/api/me/questlines/{id}", race).session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(isOn(player, run)).isTrue();
        on(player, MONDAY.plusDays(5));
        assertThat(todaysHabits(player)).containsExactly("Run 5 km");
    }

    /**
     * What was done from the day the questline started counts for it, also earlier that day: today's
     * list shows it done. Every tap of a goal habit counts once.
     */
    @Test
    void theCountStartsOnTheDayTheQuestlineDid() throws Exception {
        var player = player();
        long cello = idOf(createHabit(player, """
                {"title": "Cello", "difficulty": "EASY", "goal": {"times": 3, "per": "WEEK"}}
                """));
        tap(player, cello);
        on(player, MONDAY.plusDays(1));
        tap(player, cello);
        clock.set(clock.instant().plus(Duration.ofHours(5)));
        long concert = questline(player, "Play a concert", MONDAY.plusDays(7));
        join(player, cello, concert);
        questlines(player).andExpect(jsonPath("$[0].habits[0].timesDone").value(1));

        tap(player, cello);
        tap(player, cello);
        questlines(player)
                .andExpect(jsonPath("$[0].habits[0].timesDone").value(3))
                .andExpect(jsonPath("$[0].habits[0].goal.times").value(3));
        // Deleted, it is gone from the questline too.
        mvc.perform(delete("/api/me/habits/{id}", cello).session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());
        questlines(player).andExpect(jsonPath("$[0].habits", empty()));
    }

    /** A habit that is off is switched on by joining, if there is a place for one more. */
    @Test
    void joiningSwitchesAHabitOn() throws Exception {
        var player = player();
        long race = questline(player, "Run the race", MONDAY.plusDays(7));
        long run = habit(player, "Run 5 km");
        setActive(player, run, false);
        for (int i = 1; i <= 10; i++) {
            habit(player, "Habit " + i);
        }

        join(player, run, race).andExpect(status().isBadRequest());
        questlines(player).andExpect(jsonPath("$[0].habits", empty()));

        jdbc.sql("UPDATE habit SET active = false WHERE user_id = :userId AND title = 'Habit 1'")
                .param("userId", player.id()).update();
        join(player, run, race).andExpect(status().isNoContent());
        assertThat(isOn(player, run)).isTrue();
        assertThat(todaysHabits(player)).contains("Run 5 km");
    }

    @Test
    void onlyOnesOwnHabitJoinsOnesOwnRunningQuestline() throws Exception {
        var player = player();
        var stranger = player();
        long race = questline(player, "Run the race", MONDAY);
        long run = habit(player, "Run 5 km");

        join(stranger, run, race).andExpect(status().isNotFound());
        join(stranger, habit(stranger, "Swim"), race).andExpect(status().isNotFound());
        join(player, run, 999_999_999).andExpect(status().isNotFound());
        mvc.perform(put("/api/me/habits/{id}/questline", run).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        // Past its deadline a questline only waits for its answer.
        on(player, MONDAY.plusDays(1));
        join(player, run, race).andExpect(status().isConflict());
        mvc.perform(post("/api/me/questlines/{id}/fail", race).session(player.session()).with(csrf()));
        join(player, run, race).andExpect(status().isConflict());
        assertThat(isOn(player, run)).isTrue();
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** A player without the starter habits. */
    private Player player() throws Exception {
        Player player = players.register("BARD", "Europe/Prague");
        jdbc.sql("DELETE FROM habit_instance WHERE user_id = :id").param("id", player.id()).update();
        jdbc.sql("UPDATE habit SET active = false, deleted_at = now() WHERE user_id = :id")
                .param("id", player.id()).update();
        return player;
    }

    /** Noon of that day in Prague, each day on the way with the player's reset, as the job would run it. */
    private void on(Player player, LocalDate day) {
        LocalDate from = LocalDate.ofInstant(clock.instant(), ZoneId.of("Europe/Prague"));
        for (LocalDate next = from.plusDays(1); !next.isAfter(day); next = next.plusDays(1)) {
            clock.set(next.atTime(12, 0).atZone(ZoneId.of("Europe/Prague")).toInstant());
            habits.rollOver(player.id());
        }
    }

    private long questline(Player player, String title, LocalDate deadline) throws Exception {
        return idOf(mvc.perform(post("/api/me/questlines").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"title": "%s", "deadline": "%s"}
                        """.formatted(title, deadline))));
    }

    /** Due every day. */
    private long habit(Player player, String title) throws Exception {
        return idOf(createHabit(player, """
                {"title": "%s", "difficulty": "EASY"}
                """.formatted(title)));
    }

    private ResultActions createHabit(Player player, String json) throws Exception {
        return mvc.perform(post("/api/me/habits").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static long idOf(ResultActions created) throws Exception {
        String body = created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(body, "$.id").longValue();
    }

    private ResultActions join(Player player, long habitId, long questlineId) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}/questline", habitId).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"questlineId\": " + questlineId + "}"));
    }

    private ResultActions leave(Player player, long habitId) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}/questline", habitId).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"questlineId\": null}"));
    }

    private ResultActions questlines(Player player) throws Exception {
        return mvc.perform(get("/api/me/questlines").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions finish(Player player, long questlineId) throws Exception {
        return mvc.perform(post("/api/me/questlines/{id}/finish", questlineId).session(player.session()).with(csrf()));
    }

    private List<String> todaysHabits(Player player) throws Exception {
        return JsonPath.read(today(player), "$[*].title");
    }

    private String today(Player player) throws Exception {
        return mvc.perform(get("/api/habits").session(player.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private long instanceOf(Player player, long habitId) throws Exception {
        return JsonPath.<List<Number>>read(today(player), "$[?(@.habitId == " + habitId + ")].instanceId")
                .getFirst().longValue();
    }

    private ResultActions tick(Player player, long habitId) throws Exception {
        return mvc.perform(post("/api/habits/{id}/complete", instanceOf(player, habitId))
                .session(player.session()).with(csrf()));
    }

    private void tap(Player player, long habitId) throws Exception {
        mvc.perform(post("/api/habits/{id}/complete", instanceOf(player, habitId))
                        .session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tapId\": \"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk());
    }

    private void setActive(Player player, long habitId, boolean active) throws Exception {
        mvc.perform(patch("/api/me/habits/{id}", habitId).session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\": " + active + "}"))
                .andExpect(status().isOk());
    }

    private boolean isOn(Player player, long habitId) throws Exception {
        String body = mvc.perform(get("/api/me/habits").session(player.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<List<Boolean>>read(body, "$[?(@.id == " + habitId + ")].active").getFirst();
    }

    private int aura(Player player, String source) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :id AND source = :source")
                .param("id", player.id()).param("source", source).query(Integer.class).single();
    }
}
