package io.github.vojtechjanku.overpowered.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Story 1 under concurrency: one submission (same player, same clientRequestId) arriving several
 * times at the same moment, like a double tap or a retry that races its original. One request
 * creates the activity (201), and every other one gets that activity back (200).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityRaceIntegrationTest {

    private static final int REQUESTS = 8;

    @Autowired
    MockMvc mvc;

    @RepeatedTest(3)
    void identicalRequestsAtOnceCreateOneActivity() throws Exception {
        var player = newPlayer();
        long guildId = newGuild(player);
        var requestId = UUID.randomUUID();

        List<MockHttpServletResponse> responses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(REQUESTS)) {
            var start = new CountDownLatch(1);
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return run5km(player, requestId);
                }));
            }
            start.countDown();
            for (var future : futures) {
                responses.add(future.get()); // rethrows whatever the thread threw
            }
        }

        assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                .containsExactlyInAnyOrder(201, 200, 200, 200, 200, 200, 200, 200);

        // Everyone was told about the same activity.
        List<Integer> ids = new ArrayList<>();
        for (var response : responses) {
            ids.add(JsonPath.read(response.getContentAsString(), "$.id"));
        }
        assertThat(ids).containsOnly(ids.getFirst());

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(1));
        // 5 km pays 50 VIT and hits for 75 damage: once, not once per request.
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(50));
        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(player))
                .andExpect(jsonPath("$.hits.length()").value(1))
                .andExpect(jsonPath("$.hits[0].damage").value(75));
    }

    private MockHttpServletResponse run5km(MockHttpSession player, UUID requestId) throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityTypeCode": "RUN", "amount": 5, "clientRequestId": "%s"}
                                """.formatted(requestId)))
                .andReturn().getResponse();
    }

    private long newGuild(MockHttpSession creator) throws Exception {
        var created = mvc.perform(post("/api/guilds").session(creator).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Racers"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");
        return id.longValue();
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "r" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "long enough", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "FIGHTER"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }
}
