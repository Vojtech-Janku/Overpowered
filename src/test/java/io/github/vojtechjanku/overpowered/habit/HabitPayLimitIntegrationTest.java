package io.github.vojtechjanku.overpowered.habit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import java.util.List;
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
 * Habits pay at most {@link Rewards#PAID_HABITS_PER_DAY} a day. The limit of active habits alone
 * is not enough: switching one off keeps today's instance, and a new habit puts another one on
 * today's list, so creating, completing and switching off could otherwise pay without end.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HabitPayLimitIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void creatingAndSwitchingOffNewHabitsPaysOnlyTenADay() throws Exception {
        var player = players.register("FIGHTER");

        for (int i = 1; i <= Rewards.PAID_HABITS_PER_DAY; i++) {
            long habitId = newHabit(player, "Habit " + i);
            complete(player, "Habit " + i).andExpect(jsonPath("$.reward.xp[0].amount").value(50));
            switchOff(player, habitId);
        }

        long eleventh = newHabit(player, "Habit 11");
        complete(player, "Habit 11")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habit.status").value("DONE"))
                .andExpect(jsonPath("$.reward.xp", empty()))
                .andExpect(jsonPath("$.reward.gold").value(0))
                .andExpect(jsonPath("$.reward.damage").value(0));
        switchOff(player, eleventh);

        assertThat(players.totalXp(player, "STR")).isEqualTo(Rewards.PAID_HABITS_PER_DAY * Rewards.XP_HARD);
    }

    private long newHabit(Player player, String title) throws Exception {
        var created = mvc.perform(post("/api/me/habits").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "difficulty": "HARD", "stats": ["STR"]}
                                """.formatted(title)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");
        return id.longValue();
    }

    private ResultActions complete(Player player, String title) throws Exception {
        String today = mvc.perform(get("/api/habits").session(player.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(today, "$[?(@.title == '%s')].instanceId".formatted(title));
        return mvc.perform(post("/api/habits/{id}/complete", ids.getFirst().longValue())
                .session(player.session()).with(csrf()));
    }

    private void switchOff(Player player, long habitId) throws Exception {
        mvc.perform(patch("/api/me/habits/{id}", habitId).session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\": false}"))
                .andExpect(status().isOk());
    }
}
