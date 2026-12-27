package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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
 * Habits due on chosen days of the week. Every player here is a Bard in Europe/Prague, so the
 * player's today is today in Prague.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HabitDaysIntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final List<String> WEEK = Arrays.stream(DayOfWeek.values()).map(DayOfWeek::name).toList();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    HabitService habitService;

    @Test
    void aNewHabitIsDueEveryDay() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "Run", "difficulty": "EASY"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.days", contains(WEEK.toArray())));

        // The class's starter habits too.
        String all = mvc.perform(get("/api/me/habits").session(player))
                .andReturn().getResponse().getContentAsString();
        List<List<String>> days = JsonPath.read(all, "$[*].days");
        assertThat(days).hasSize(3).allSatisfy(d -> assertThat(d).containsExactlyElementsOf(WEEK));
    }

    @Test
    void aHabitNotDueTodayIsNotOnTodaysList() throws Exception {
        var player = newPlayer();
        List<String> otherDays = allButToday();
        List<String> shuffled = new ArrayList<>(otherDays.reversed());

        var result = create(player, body("Stretch", shuffled))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.days", contains(otherDays.toArray())));
        long habitId = idOf(result);

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$[?(@.title == 'Stretch')]").isEmpty());
        assertThat(countInstances(habitId)).isZero();

        // The generator puts it on the days it is due, and only on those.
        habitService.generateFor(userIdOf(player), today().plusDays(7));
        assertThat(countInstances(habitId)).isZero();
        habitService.generateFor(userIdOf(player), today().plusDays(1));
        assertThat(countInstances(habitId)).isEqualTo(1);
    }

    @Test
    void daysMustNameAtLeastOneRealDay() throws Exception {
        var player = newPlayer();

        create(player, """
                {"title": "Run", "difficulty": "EASY", "days": []}
                """).andExpect(status().isBadRequest());
        create(player, """
                {"title": "Run", "difficulty": "EASY", "days": ["FUNDAY"]}
                """).andExpect(status().isBadRequest());

        long habitId = idOf(create(player, body("Run", WEEK)).andExpect(status().isCreated()));
        edit(player, habitId, """
                {"title": "Run", "difficulty": "EASY", "days": []}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void anEditThatAddsTodayPutsTheHabitOnTodaysList() throws Exception {
        var player = newPlayer();
        long habitId = idOf(create(player, body("Stretch", allButToday())).andExpect(status().isCreated()));

        edit(player, habitId, body("Stretch", WEEK))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days", contains(WEEK.toArray())));

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$[?(@.title == 'Stretch')].status").value("OPEN"));
    }

    @Test
    void anEditThatRemovesTodayTakesAnOpenItemOff() throws Exception {
        var player = newPlayer();
        long habitId = idOf(create(player, body("Stretch", WEEK)).andExpect(status().isCreated()));
        assertThat(countInstances(habitId)).isEqualTo(1);

        edit(player, habitId, body("Stretch", allButToday())).andExpect(status().isOk());

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$[?(@.title == 'Stretch')]").isEmpty());
        assertThat(countInstances(habitId)).isZero();
    }

    @Test
    void anEditThatRemovesTodayKeepsADoneItem() throws Exception {
        var player = newPlayer();
        long habitId = idOf(create(player, body("Stretch", WEEK)).andExpect(status().isCreated()));
        mvc.perform(post("/api/habits/{id}/complete", todayInstanceId(player, habitId)).session(player).with(csrf()))
                .andExpect(status().isOk());

        edit(player, habitId, body("Stretch", allButToday())).andExpect(status().isOk());

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$[?(@.title == 'Stretch')].status").value("DONE"));
        assertThat(countInstances(habitId)).isEqualTo(1);
    }

    @Test
    void switchingOnAHabitNotDueTodayAddsNothingToday() throws Exception {
        var player = newPlayer();
        long habitId = idOf(create(player, body("Stretch", allButToday())).andExpect(status().isCreated()));

        setActive(player, habitId, false).andExpect(status().isOk());
        setActive(player, habitId, true).andExpect(status().isOk());

        assertThat(countInstances(habitId)).isZero();
    }

    // --- Helpers ------------------------------------------------------------------------------

    private static LocalDate today() {
        return LocalDate.now(PRAGUE);
    }

    /** Every day of the week but today, in week order. */
    private static List<String> allButToday() {
        String today = today().getDayOfWeek().name();
        return WEEK.stream().filter(day -> !day.equals(today)).toList();
    }

    private static String body(String title, List<String> days) {
        String list = days.stream().map(day -> "\"" + day + "\"").collect(Collectors.joining(", ", "[", "]"));
        return """
                {"title": "%s", "difficulty": "EASY", "days": %s}
                """.formatted(title, list);
    }

    private ResultActions create(MockHttpSession player, String json) throws Exception {
        return mvc.perform(post("/api/me/habits").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions edit(MockHttpSession player, long habitId, String json) throws Exception {
        return mvc.perform(put("/api/me/habits/{id}", habitId).session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions setActive(MockHttpSession player, long habitId, boolean active) throws Exception {
        return mvc.perform(patch("/api/me/habits/{id}", habitId).session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"active": %s}
                        """.formatted(active)));
    }

    private static long idOf(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long todayInstanceId(MockHttpSession player, long habitId) throws Exception {
        String today = mvc.perform(get("/api/habits").session(player)).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(today, "$[?(@.habitId == %d)].instanceId".formatted(habitId));
        return ids.getFirst().longValue();
    }

    /** Registers a fresh Bard and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "d" + UUID.randomUUID().toString().substring(0, 12);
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

    private int countInstances(long habitId) {
        return jdbc.sql("SELECT count(*) FROM habit_instance WHERE habit_id = :habitId")
                .param("habitId", habitId)
                .query(Integer.class)
                .single();
    }
}
