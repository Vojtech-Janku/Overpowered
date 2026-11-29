package io.github.vojtechjanku.overpowered.activity;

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
 * Logging activities, from the HTTP request to the XP ledger and the status window, against a
 * real Postgres. V1 seeds the mapping used here: a run gives 10 VIT and 5 STR per km, with a cap
 * of 500 km. Every test registers its own player, because all test classes share one database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityFlowIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void loggedActivityShowsUpAsXpAndLevelInTheStatus() throws Exception {
        var player = newPlayer();

        logActivity(player, "RUN", "12", UUID.randomUUID())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.activityTypeCode").value("RUN"))
                .andExpect(jsonPath("$.amount").value(12));

        // 12 km x 10 = 120 VIT: past level 1 (60 XP), short of level 2 (170 XP).
        // 12 km x 5 = 60 STR: exactly level 1. A run maps to nothing else, so INT stays at 0.
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classCode").value("BARD"))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(120))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].level").value(1))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].xpIntoLevel").value(60))
                .andExpect(jsonPath("$.stats[?(@.code == 'STR')].totalXp").value(60))
                .andExpect(jsonPath("$.stats[?(@.code == 'INT')].totalXp").value(0));
    }

    @Test
    void newPlayerHasEveryStatAtZero() throws Exception {
        mvc.perform(get("/api/me/status").session(newPlayer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.length()").value(6))
                .andExpect(jsonPath("$.stats[*].totalXp", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is(0))));
    }

    // --- Story 1: idempotent submission ------------------------------------------------------

    @Test
    void repeatedRequestReturnsTheOriginalAndGivesXpOnce() throws Exception {
        var player = newPlayer();
        var requestId = UUID.randomUUID();

        var first = logActivity(player, "RUN", "5", requestId)
                .andExpect(status().isCreated())
                .andReturn();
        Integer firstId = JsonPath.read(first.getResponse().getContentAsString(), "$.id");

        // A retry of the same submission: 200, the same activity, no new XP.
        logActivity(player, "RUN", "5", requestId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstId));

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(50));
    }

    @Test
    void requestIdIsOnlyUniquePerPlayer() throws Exception {
        // The constraint is UNIQUE (user_id, client_request_id): two players may send the same id.
        var requestId = UUID.randomUUID();

        logActivity(newPlayer(), "RUN", "5", requestId).andExpect(status().isCreated());
        logActivity(newPlayer(), "RUN", "5", requestId).andExpect(status().isCreated());
    }

    // --- Story 4: the server decides the XP --------------------------------------------------

    @Test
    void fractionalXpIsRoundedDown() throws Exception {
        var player = newPlayer();

        // 5.35 km x 10 = 53.5 -> 53, never rounded up.
        logActivity(player, "RUN", "5.35", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(53));
    }

    @Test
    void activityTooSmallForAnyXpIsStillLogged() throws Exception {
        var player = newPlayer();

        // 0.05 km x 10 = 0.5 -> 0 XP: the activity counts, but no zero-XP row is written.
        logActivity(player, "RUN", "0.05", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(0));
    }

    @Test
    void amountOverTheCapIsRejectedAndLeavesNoTrace() throws Exception {
        var player = newPlayer();

        logActivity(player, "RUN", "501", UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("At most 500 km per activity"));

        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(0));
    }

    @Test
    void amountExactlyAtTheCapIsAccepted() throws Exception {
        // Push-ups, not a run: 500 km is over the 50 km day cap. 100 reps is the per-activity cap
        // and under the 500-rep day cap, so only the per-activity rule is tested here.
        logActivity(newPlayer(), "PUSHUPS", "100", UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    void unknownActivityTypeIsABadRequest() throws Exception {
        logActivity(newPlayer(), "TELEPORT", "1", UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown activity type 'TELEPORT'"));
    }

    @Test
    void invalidBodyIsABadRequest() throws Exception {
        var player = newPlayer();

        logActivity(player, "RUN", "0", UUID.randomUUID()).andExpect(status().isBadRequest());
        logActivity(player, "RUN", "-3", UUID.randomUUID()).andExpect(status().isBadRequest());
        mvc.perform(post("/api/activities").session(player).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityTypeCode": "RUN", "amount": 5}
                                """))
                .andExpect(status().isBadRequest());
    }

    // --- The day cap (day 3, step 11) ----------------------------------------------------------

    @Test
    void theDayCapCountsEverythingLoggedToday() throws Exception {
        var player = newPlayer();

        logActivity(player, "RUN", "30", UUID.randomUUID()).andExpect(status().isCreated());
        logActivity(player, "RUN", "21", UUID.randomUUID())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("At most 50 km per day"));
        logActivity(player, "RUN", "20", UUID.randomUUID()).andExpect(status().isCreated());

        // 50 km, the full day: 500 VIT, and the rejected 21 km left no trace.
        mvc.perform(get("/api/activities").session(player))
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/me/status").session(player))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(500));
    }

    @Test
    void theDayCapIsPerActivityType() throws Exception {
        var player = newPlayer();

        logActivity(player, "RUN", "50", UUID.randomUUID()).andExpect(status().isCreated());
        logActivity(player, "STUDY", "45", UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    void aRetryOnAFullDayStillReturnsTheOriginal() throws Exception {
        var player = newPlayer();
        var requestId = UUID.randomUUID();

        logActivity(player, "RUN", "50", requestId).andExpect(status().isCreated());
        // The repeat check comes before the cap: a retry of an accepted activity is not "too much".
        logActivity(player, "RUN", "50", requestId).andExpect(status().isOk());
    }

    // --- Listing and access -----------------------------------------------------------------

    @Test
    void playerSeesOnlyTheirOwnActivitiesNewestFirst() throws Exception {
        var player = newPlayer();
        var someoneElse = newPlayer();

        logActivity(player, "RUN", "3", UUID.randomUUID()).andExpect(status().isCreated());
        logActivity(player, "STUDY", "45", UUID.randomUUID()).andExpect(status().isCreated());
        logActivity(someoneElse, "PUSHUPS", "20", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/activities").session(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].activityTypeCode").value("STUDY"))
                .andExpect(jsonPath("$[1].activityTypeCode").value("RUN"));
    }

    @Test
    void activitiesAndStatusNeedALogin() throws Exception {
        mvc.perform(get("/api/activities")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/status")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/activities").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("RUN", "5", UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Registers a fresh player and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "p" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%s", "password": "long enough", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "BARD"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    private ResultActions logActivity(MockHttpSession player, String type, String amount, UUID requestId)
            throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(type, amount, requestId)));
    }

    /** The amount is passed as text so values like 5.35 reach the server exactly as written. */
    private static String body(String type, String amount, UUID requestId) {
        return """
                {"activityTypeCode": "%s", "amount": %s, "clientRequestId": "%s"}
                """.formatted(type, amount, requestId);
    }
}
