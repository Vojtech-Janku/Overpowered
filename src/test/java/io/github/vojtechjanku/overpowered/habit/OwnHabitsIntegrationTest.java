package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.progression.Rewards;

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
 * A player's own habits: create in one line, list, edit, switch on and off, delete. Every player here is
 * a Bard, who starts with two habits ("Draw something" and "Write a poem") and CHA as main stat.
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
                {"title": "Study Spring", "difficulty": "MEDIUM", "stats": ["DEX", "INT"]}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Study Spring"))
                .andExpect(jsonPath("$.difficulty").value("MEDIUM"))
                .andExpect(jsonPath("$.stats", contains("INT", "DEX")))
                .andExpect(jsonPath("$.active").value(true));

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.title == 'Study Spring')].status").value("OPEN"));
    }

    @Test
    void noStatsMeansTheMainStatOfTheClass() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "Sketch", "difficulty": "EASY"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stats", contains("CHA")));
        create(player, """
                {"title": "Sketch again", "difficulty": "EASY", "stats": []}
                """)
                .andExpect(jsonPath("$.stats", contains("CHA")));
    }

    @Test
    void invalidBodiesAreBadRequests() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "%s", "difficulty": "EASY"}
                """.formatted("x".repeat(65))).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Run"}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Run", "difficulty": "LEGENDARY"}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Run", "difficulty": "EASY", "stats": ["LCK"]}
                """).andExpect(status().isBadRequest());

        assertThat(countHabits(userIdOf(player))).isEqualTo(2);
    }

    @Test
    void aDuplicateTitleIsAConflict() throws Exception {
        var player = newPlayer();
        String body = """
                {"title": "Run", "difficulty": "EASY", "stats": ["TEN"]}
                """;

        create(player, body).andExpect(status().isCreated());
        create(player, body).andExpect(status().isConflict());
        // A starter habit's title is taken too.
        create(player, """
                {"title": "Write a poem", "difficulty": "HARD"}
                """).andExpect(status().isConflict());

        assertThat(countHabits(userIdOf(player))).isEqualTo(3);
    }

    @Test
    void atMostTenHabitsCanBeActive() throws Exception {
        var player = newPlayer();
        for (int i = 3; i <= 10; i++) {
            createAndGetId(player, "Habit " + i);
        }

        create(player, """
                {"title": "Habit 11", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());

        // Switching one off makes room; switching it back on while full is refused the same way.
        long third = createdId(player, "Habit 3");
        setActive(player, third, false).andExpect(status().isOk());
        long eleventh = createAndGetId(player, "Habit 11");
        setActive(player, third, true).andExpect(status().isBadRequest());
        setActive(player, eleventh, false).andExpect(status().isOk());
        setActive(player, third, true).andExpect(status().isOk());
    }

    @Test
    void theListShowsSwitchedOffHabitsToo() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        setActive(player, habitId, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(habitId))
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(get("/api/me/habits").session(player))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.title == 'Run')].active").value(false));
    }

    @Test
    void switchingOffKeepsTodayButStopsTomorrow() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");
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
        long habitId = createAndGetId(player, "Run");
        setActive(player, habitId, false).andExpect(status().isOk());
        // As if it had been switched off before today: yesterday's instance is its last one.
        jdbc.sql("UPDATE habit_instance SET period_start = period_start - 1 WHERE habit_id = :habitId")
                .param("habitId", habitId)
                .update();

        setActive(player, habitId, true).andExpect(status().isOk());

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.title == 'Run')].status").value("OPEN"));
    }

    @Test
    void anEditChangesWhatTheHabitPaysFromNowOn() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        edit(player, habitId, """
                {"title": "  Run 5 km ", "difficulty": "HARD", "stats": ["TEN", "STR"]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(habitId))
                .andExpect(jsonPath("$.title").value("Run 5 km"))
                .andExpect(jsonPath("$.difficulty").value("HARD"))
                .andExpect(jsonPath("$.stats", contains("STR", "TEN")))
                .andExpect(jsonPath("$.active").value(true));

        // Today's instance is the same one, showing the habit as it is now, and completing it
        // pays by the edit.
        String today = mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.habitId == %d)].title".formatted(habitId)).value("Run 5 km"))
                .andExpect(jsonPath("$[?(@.habitId == %d)].difficulty".formatted(habitId)).value("HARD"))
                .andReturn().getResponse().getContentAsString();
        List<Number> instanceIds = JsonPath.read(today, "$[?(@.habitId == %d)].instanceId".formatted(habitId));
        mvc.perform(post("/api/habits/{id}/complete", instanceIds.getFirst().longValue()).session(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.xp[*].stat", contains("STR", "TEN")))
                .andExpect(jsonPath("$.reward.xp[*].amount", contains(Rewards.XP_HARD / 2, Rewards.XP_HARD / 2)));
        assertThat(countInstances(habitId)).isEqualTo(1);
    }

    @Test
    void anEditWithNoStatsTrainsTheMainStatAndMayKeepItsTitle() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        edit(player, habitId, """
                {"title": "Run", "difficulty": "MEDIUM", "stats": []}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Run"))
                .andExpect(jsonPath("$.difficulty").value("MEDIUM"))
                .andExpect(jsonPath("$.stats", contains("CHA")));
    }

    @Test
    void anEditToAnotherHabitsTitleIsAConflict() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        edit(player, habitId, """
                {"title": "Write a poem", "difficulty": "EASY"}
                """).andExpect(status().isConflict());

        assertThat(jdbc.sql("SELECT title FROM habit WHERE id = :id")
                .param("id", habitId).query(String.class).single()).isEqualTo("Run");
    }

    @Test
    void anInvalidEditIsABadRequest() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        edit(player, habitId, """
                {"title": " ", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());
        edit(player, habitId, """
                {"title": "Run"}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void anotherPlayersHabitCannotBeEdited() throws Exception {
        long habitId = createAndGetId(newPlayer(), "Run");
        String body = """
                {"title": "Mine now", "difficulty": "HARD"}
                """;

        edit(newPlayer(), habitId, body).andExpect(status().isNotFound());
        edit(newPlayer(), Long.MAX_VALUE, body).andExpect(status().isNotFound());

        assertThat(jdbc.sql("SELECT title FROM habit WHERE id = :id")
                .param("id", habitId).query(String.class).single()).isEqualTo("Run");
    }

    @Test
    void anotherPlayersHabitIsNotFound() throws Exception {
        long habitId = createAndGetId(newPlayer(), "Run");

        setActive(newPlayer(), habitId, false).andExpect(status().isNotFound());
        setActive(newPlayer(), Long.MAX_VALUE, false).andExpect(status().isNotFound());

        assertThat(jdbc.sql("SELECT active FROM habit WHERE id = :id")
                .param("id", habitId).query(Boolean.class).single()).isTrue();
    }

    @Test
    void habitsStayInTheOrderThePlayerPutsThemIn() throws Exception {
        var player = newPlayer();
        assertThat(titles(player, "/api/me/habits")).containsExactly("Draw something", "Write a poem");
        // A new habit goes last, whatever its name.
        long run = createAndGetId(player, "A run");
        assertThat(titles(player, "/api/me/habits")).containsExactly("Draw something", "Write a poem", "A run");
        long draw = createdId(player, "Draw something");
        long poem = createdId(player, "Write a poem");

        place(player, run, draw).andExpect(status().isNoContent());
        assertThat(titles(player, "/api/me/habits")).containsExactly("A run", "Draw something", "Write a poem");
        assertThat(titles(player, "/api/habits")).containsExactly("A run", "Draw something", "Write a poem");

        place(player, draw, null).andExpect(status().isNoContent());
        assertThat(titles(player, "/api/me/habits")).containsExactly("A run", "Write a poem", "Draw something");

        // Before itself, or before a habit deleted meanwhile: nothing breaks, it goes last.
        deleteHabit(player, poem).andExpect(status().isNoContent());
        place(player, run, poem).andExpect(status().isNoContent());
        assertThat(titles(player, "/api/me/habits")).containsExactly("Draw something", "A run");

        createAndGetId(player, "Bake");
        assertThat(titles(player, "/api/habits")).containsExactly("Draw something", "A run", "Bake");
    }

    /** A habit that isn't on today's list keeps its place among the others. */
    @Test
    void aHabitThatIsOffKeepsItsPlace() throws Exception {
        var player = newPlayer();
        long run = createAndGetId(player, "Run");
        long poem = createdId(player, "Write a poem");
        setActive(player, poem, false).andExpect(status().isOk());

        place(player, run, createdId(player, "Draw something")).andExpect(status().isNoContent());

        assertThat(titles(player, "/api/me/habits")).containsExactly("Run", "Draw something", "Write a poem");
    }

    @Test
    void anotherPlayersHabitCannotBeMovedNorUsedAsAPlace() throws Exception {
        var owner = newPlayer();
        var other = newPlayer();
        long owners = createdId(owner, "Draw something");

        place(other, owners, null).andExpect(status().isNotFound());
        place(other, createdId(other, "Draw something"), owners).andExpect(status().isNoContent());

        assertThat(titles(owner, "/api/me/habits")).containsExactly("Draw something", "Write a poem");
        assertThat(titles(other, "/api/me/habits")).containsExactly("Write a poem", "Draw something");
    }

    @Test
    void aDeletedHabitLeavesTheListsAndTodaysUnfinishedDay() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

        deleteHabit(player, habitId).andExpect(status().isNoContent());

        mvc.perform(get("/api/me/habits").session(player))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.title == 'Run')]").isEmpty());
        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.title == 'Run')]").isEmpty());
        assertThat(countInstances(habitId)).isZero();
        // It is never on a later day either.
        habitService.generateFor(userIdOf(player), LocalDate.now().plusDays(2));
        assertThat(countInstances(habitId)).isZero();
    }

    @Test
    void aDeletedHabitKeepsWhatItPaid() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");
        long userId = userIdOf(player);
        mvc.perform(post("/api/habits/{id}/complete", todayInstanceId(player, habitId)).session(player).with(csrf()))
                .andExpect(status().isOk());
        int xp = totalXp(userId);

        deleteHabit(player, habitId).andExpect(status().isNoContent());

        assertThat(totalXp(userId)).isEqualTo(xp).isPositive();
        // The day it was done stays in the records, off today's list.
        assertThat(countInstances(habitId)).isEqualTo(1);
        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.title == 'Run')]").isEmpty());
    }

    @Test
    void aDeletedHabitFreesItsTitleAndItsPlace() throws Exception {
        var player = newPlayer();
        long run = createAndGetId(player, "Run");
        deleteHabit(player, run).andExpect(status().isNoContent());
        createAndGetId(player, "Run");

        for (int i = 4; i <= 10; i++) {
            createAndGetId(player, "Habit " + i);
        }
        deleteHabit(player, createdId(player, "Habit 4")).andExpect(status().isNoContent());
        createAndGetId(player, "Habit 11");
    }

    @Test
    void aDeletedHabitIsGoneForGood() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");
        deleteHabit(player, habitId).andExpect(status().isNoContent());

        deleteHabit(player, habitId).andExpect(status().isNotFound());
        edit(player, habitId, """
                {"title": "Run again", "difficulty": "EASY"}
                """).andExpect(status().isNotFound());
        setActive(player, habitId, true).andExpect(status().isNotFound());
    }

    @Test
    void anotherPlayersHabitCannotBeDeleted() throws Exception {
        var owner = newPlayer();
        long habitId = createAndGetId(owner, "Run");

        deleteHabit(newPlayer(), habitId).andExpect(status().isNotFound());
        deleteHabit(newPlayer(), Long.MAX_VALUE).andExpect(status().isNotFound());

        mvc.perform(get("/api/me/habits").session(owner))
                .andExpect(jsonPath("$[?(@.title == 'Run')].active").value(true));
    }

    @Test
    void aPatchWithoutActiveIsABadRequest() throws Exception {
        var player = newPlayer();
        long habitId = createAndGetId(player, "Run");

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
                                {"title": "Run", "difficulty": "EASY"}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/me/habits/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active": false}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/habits/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Run", "difficulty": "EASY"}
                                """))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/me/habits/1").with(csrf())).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions create(MockHttpSession player, String json) throws Exception {
        return mvc.perform(post("/api/me/habits").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private long createAndGetId(MockHttpSession player, String title) throws Exception {
        var result = create(player, """
                {"title": "%s", "difficulty": "EASY"}
                """.formatted(title))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long createdId(MockHttpSession player, String title) {
        return jdbc.sql("SELECT id FROM habit WHERE user_id = :userId AND title = :title")
                .param("userId", userIdOf(player))
                .param("title", title)
                .query(Long.class)
                .single();
    }

    private ResultActions edit(MockHttpSession player, long habitId, String json) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}", habitId).session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions deleteHabit(MockHttpSession player, long habitId) throws Exception {
        return mvc.perform(delete("/api/me/habits/{id}", habitId).session(player).with(csrf()));
    }

    private long todayInstanceId(MockHttpSession player, long habitId) throws Exception {
        String today = mvc.perform(get("/api/habits").session(player)).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(today, "$[?(@.habitId == %d)].instanceId".formatted(habitId));
        return ids.getFirst().longValue();
    }

    private ResultActions place(MockHttpSession session, long habitId, Long beforeHabitId) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}/place", habitId).session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"beforeHabitId\": %s}".formatted(beforeHabitId)));
    }

    private List<String> titles(MockHttpSession session, String list) throws Exception {
        return JsonPath.read(mvc.perform(get(list).session(session)).andReturn().getResponse().getContentAsString(),
                "$[*].title");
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

    private int countHabits(long userId) {
        return jdbc.sql("SELECT count(*) FROM habit WHERE user_id = :userId")
                .param("userId", userId)
                .query(Integer.class)
                .single();
    }

    private int totalXp(long userId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId")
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
