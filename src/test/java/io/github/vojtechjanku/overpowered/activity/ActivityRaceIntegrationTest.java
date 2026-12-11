package io.github.vojtechjanku.overpowered.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Story 1 under concurrency: one completion (same player, same quest) arriving several times at
 * the same moment, like a double tap or a retry that races its original. One request records the
 * activity, and every request gets the same answer, with the reward paid once.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityRaceIntegrationTest {

    private static final int REQUESTS = 8;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @RepeatedTest(3)
    void identicalCompletionsAtOnceRecordOneActivity() throws Exception {
        var player = players.register("FIGHTER");
        long guildId = players.newGuild(player);
        long questId = players.newQuest(player, "Race", "MEDIUM", "[\"STR\", \"TEN\"]");

        List<MockHttpServletResponse> responses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(REQUESTS)) {
            var start = new CountDownLatch(1);
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return players.completeQuest(player, questId).andReturn().getResponse();
                }));
            }
            start.countDown();
            for (var future : futures) {
                responses.add(future.get()); // rethrows whatever the thread threw
            }
        }

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200);
        // Everyone was told the same thing, the reward included.
        List<String> bodies = new ArrayList<>();
        for (var response : responses) {
            bodies.add(response.getContentAsString());
        }
        assertThat(bodies).containsOnly(bodies.getFirst());

        assertThat(jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :userId")
                .param("userId", player.id()).query(Integer.class).single()).isEqualTo(1);
        // MEDIUM over STR and TEN pays 13 + 12 and hits for 25: once, not once per request.
        assertThat(players.totalXp(player, "STR")).isEqualTo(13);
        assertThat(players.gold(player)).isEqualTo(10);
        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(player.session()))
                .andExpect(jsonPath("$.hits.length()").value(1))
                .andExpect(jsonPath("$.hits[0].damage").value(25));
    }
}
