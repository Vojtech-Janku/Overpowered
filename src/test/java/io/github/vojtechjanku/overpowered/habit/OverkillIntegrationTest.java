package io.github.vojtechjanku.overpowered.habit;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Overkill (step 13): an activity that completes a habit with at least twice its threshold earns
 * aura, once per activity. Runs stay under the 50 km day cap. OVERKILL_AURA is 3.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OverkillIntegrationTest {

    private static final int OVERKILL_AURA = 3;

    @Autowired
    MockMvc mvc;

    @Test
    void twiceTheThresholdEarnsAura() throws Exception {
        var player = newPlayer();
        createRunHabit(player, "Run 3 km", "3");

        run(player, "6");

        assertAura(player, OVERKILL_AURA);
    }

    @Test
    void lessThanTwiceCompletesTheHabitButEarnsNoAura() throws Exception {
        var player = newPlayer();
        createRunHabit(player, "Run 3 km", "3");

        run(player, "5.99");

        mvc.perform(get("/api/habits").session(player)).andExpect(jsonPath("$[0].status").value("DONE"));
        assertAura(player, 0);
    }

    @Test
    void oneActivityOverkillingTwoHabitsPaysOnce() throws Exception {
        var player = newPlayer();
        createRunHabit(player, "Run 2 km", "2");
        createRunHabit(player, "Run 3 km", "3");

        run(player, "6");

        mvc.perform(get("/api/habits").session(player))
                .andExpect(jsonPath("$[0].status").value("DONE"))
                .andExpect(jsonPath("$[1].status").value("DONE"));
        assertAura(player, OVERKILL_AURA);
    }

    @Test
    void aHabitAlreadyDoneTodayCannotBeOverkilledLater() throws Exception {
        var player = newPlayer();
        createRunHabit(player, "Run 3 km", "3");

        run(player, "3");
        run(player, "6");

        assertAura(player, 0);
    }

    @Test
    void anActivityWithoutAHabitEarnsNoAura() throws Exception {
        var player = newPlayer();

        run(player, "20");

        assertAura(player, 0);
    }

    @Test
    void aTapNeverOverkills() throws Exception {
        var player = newPlayer();
        createRunHabit(player, "Run 3 km", "3");
        var today = mvc.perform(get("/api/habits").session(player)).andReturn();
        Number instanceId = JsonPath.read(today.getResponse().getContentAsString(), "$[0].instanceId");

        mvc.perform(post("/api/habits/{id}/complete", instanceId.longValue()).session(player).with(csrf()))
                .andExpect(status().isOk());

        assertAura(player, 0);
    }

    // --- Helpers ------------------------------------------------------------------------------

    private void createRunHabit(MockHttpSession player, String title, String threshold) throws Exception {
        mvc.perform(post("/api/me/habits").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "activityTypeCode": "RUN", "threshold": %s}
                                """.formatted(title, threshold)))
                .andExpect(status().isCreated());
    }

    private ResultActions run(MockHttpSession player, String km) throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityTypeCode": "RUN", "amount": %s, "clientRequestId": "%s"}
                                """.formatted(km, UUID.randomUUID())))
                .andExpect(status().isCreated());
    }

    private void assertAura(MockHttpSession player, int expected) throws Exception {
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'AURA')].totalXp").value(expected));
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "k" + UUID.randomUUID().toString().substring(0, 12);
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
