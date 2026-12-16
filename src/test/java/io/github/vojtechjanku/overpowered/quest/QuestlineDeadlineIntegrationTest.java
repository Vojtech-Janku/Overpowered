package io.github.vojtechjanku.overpowered.quest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The questline that nobody answered for: a week after its deadline it fails on its own. The
 * clock is the test's, and scheduling is off, so the test runs the job itself. The annotations
 * match {@code DailyResetIntegrationTest}'s, so the two share one Spring context.
 *
 * <pre>
 * Moment (UTC)        Prague (UTC+1)
 * Nov 23, 12:00       Nov 23, 13:00     the questline starts, due Nov 24
 * Dec 1, 22:30        Dec 1, 23:30      the 7th day after the deadline: still waiting
 * Dec 1, 23:30        Dec 2, 00:30      the 8th day: it fails (in UTC it is still Dec 1)
 * </pre>
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class QuestlineDeadlineIntegrationTest {

    private static final Instant NOON = Instant.parse("2026-11-23T12:00:00Z");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    QuestlineDeadlineJob job;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        clock.set(NOON);
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void anUnansweredQuestlineFailsAWeekAfterItsDeadline() throws Exception {
        var player = players.register("FIGHTER", "Europe/Prague");
        var created = mvc.perform(post("/api/me/questlines").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Paint the fence", "deadline": "2026-11-24"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long questlineId = ((Number) JsonPath.read(created, "$.id")).longValue();
        mvc.perform(post("/api/me/quests").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Buy paint", "difficulty": "EASY", "questlineId": %d}
                                """.formatted(questlineId)))
                .andExpect(status().isCreated());

        clock.set(Instant.parse("2026-12-01T22:30:00Z"));
        job.failUnanswered();
        assertThat(statusOf(questlineId)).isEqualTo("OPEN");
        assertThat(failedAura(player)).isZero();

        clock.set(Instant.parse("2026-12-01T23:30:00Z"));
        job.failUnanswered();
        assertThat(statusOf(questlineId)).isEqualTo("FAILED");
        assertThat(failedAura(player)).isEqualTo(-10);
        mvc.perform(get("/api/me/quests").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", contains("Buy paint")));

        // The job runs every 15 minutes: the next run costs nothing more.
        job.failUnanswered();
        assertThat(failedAura(player)).isEqualTo(-10);
    }

    private String statusOf(long questlineId) {
        return jdbc.sql("SELECT status FROM questline WHERE id = :id")
                .param("id", questlineId).query(String.class).single();
    }

    private long failedAura(Player player) {
        return jdbc.sql("""
                        SELECT COALESCE(SUM(amount), 0) FROM xp_event
                        WHERE user_id = :userId AND source = 'QUESTLINE_FAILED'
                        """)
                .param("userId", player.id()).query(Long.class).single();
    }
}
