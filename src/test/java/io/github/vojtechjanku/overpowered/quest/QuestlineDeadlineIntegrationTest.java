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
 * Questline rules that turn on the player's own day, with a clock the test moves. The questline
 * nobody answered for fails on its own a week after its deadline; a questline pays Aura only when
 * finished on a later day than it started. Scheduling is off, so the test runs the job itself.
 * The annotations match {@code DailyResetIntegrationTest}'s, so the two share one Spring context.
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

    /**
     * The start day and the finish day are the player's, not UTC's.
     *
     * <pre>
     * Moment (UTC)        Prague (UTC+1)
     * Nov 23, 22:30       Nov 23, 23:30     A starts
     * Nov 23, 23:30       Nov 24, 00:30     A finishes: another Prague day (same UTC day), pays
     *                                       B starts
     * Nov 24, 12:00       Nov 24, 13:00     B finishes: the same Prague day (another UTC day), pays nothing
     * </pre>
     */
    @Test
    void aQuestlinePaysWhenFinishedOnALaterDayThanItStartedInThePlayersZone() throws Exception {
        var player = players.register("BARD", "Europe/Prague");

        clock.set(Instant.parse("2026-11-23T22:30:00Z"));
        long first = doneQuestline(player, "Learn a song");
        clock.set(Instant.parse("2026-11-23T23:30:00Z"));
        finish(player, first).andExpect(jsonPath("$.reward.aura").value(10));

        long second = doneQuestline(player, "Fix the bike");
        clock.set(Instant.parse("2026-11-24T12:00:00Z"));
        finish(player, second)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.aura").value(0));
    }

    /** A questline due a week later, with one quest, done. */
    private long doneQuestline(Player player, String title) throws Exception {
        var created = mvc.perform(post("/api/me/questlines").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "deadline": "2026-12-01"}
                                """.formatted(title)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long questlineId = ((Number) JsonPath.read(created, "$.id")).longValue();
        var quest = mvc.perform(post("/api/me/quests").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s: the step", "difficulty": "EASY", "questlineId": %d}
                                """.formatted(title, questlineId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        players.completeQuest(player, ((Number) JsonPath.read(quest, "$.id")).longValue())
                .andExpect(status().isOk());
        return questlineId;
    }

    private org.springframework.test.web.servlet.ResultActions finish(Player player, long questlineId)
            throws Exception {
        return mvc.perform(post("/api/me/questlines/{id}/finish", questlineId)
                .session(player.session()).with(csrf()));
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
