package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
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
 * Step 6: every activity of a guild member hits the guild's raid with its XP as damage. A run
 * pays 10 VIT + 5 STR per km, so 5 km is 75 damage and a 3 km tap is 45.
 *
 * <p>The tests that need the hit itself are disabled until step 7 (RaidService.hit) is written;
 * they are its acceptance tests. The enabled ones hold already and must keep holding.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RaidHitIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void seedBoss() {
        jdbc.sql("""
                INSERT INTO boss (code, name, tagline, hp_per_member)
                VALUES ('TEST_BOSS', 'Test boss', 'Exists so the tests have someone to hit.', 100)
                ON CONFLICT DO NOTHING
                """).update();
    }

    // --- Hold already --------------------------------------------------------------------------

    @Test
    void aPlayerWithoutAGuildLogsNormally() throws Exception {
        var loner = newPlayer();

        run(loner, "5", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/me/status").session(loner))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(50));
    }

    @Test
    void aMembersActivityIsSavedWithItsXp() throws Exception {
        var alice = newPlayer();
        newGuild(alice);

        run(alice, "5", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/me/status").session(alice))
                .andExpect(jsonPath("$.stats[?(@.code == 'VIT')].totalXp").value(50));
    }

    @Test
    void anActivityThatPaysNoXpDoesNotHit() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);

        // 0.05 km pays 0.5 VIT and 0.25 STR, both rounded down to 0.
        run(alice, "0.05", UUID.randomUUID()).andExpect(status().isCreated());

        assertThat(hitCount(guildId)).isZero();
    }

    // --- Need step 7 ---------------------------------------------------------------------------

    @Test
    void aMembersActivityHitsTheRaidWithItsXpAsDamage() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);
        int maxHp = maxHp(alice, guildId);

        run(alice, "5", UUID.randomUUID()).andExpect(status().isCreated());

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice))
                .andExpect(jsonPath("$.hpRemaining").value(maxHp - 75))
                .andExpect(jsonPath("$.hits.length()").value(1))
                .andExpect(jsonPath("$.hits[0].damage").value(75))
                .andExpect(jsonPath("$.hits[0].killingBlow").value(false));
    }

    @Test
    void everyMembersActivityHits() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        long guildId = newGuild(alice, bob);
        int maxHp = maxHp(alice, guildId);

        run(alice, "5", UUID.randomUUID());
        run(bob, "2", UUID.randomUUID());

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(bob))
                .andExpect(jsonPath("$.hpRemaining").value(maxHp - 75 - 30))
                .andExpect(jsonPath("$.hits.length()").value(2));
    }

    @Test
    void theFirstActivityOfTheWeekCreatesTheRaid() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);

        run(alice, "5", UUID.randomUUID()).andExpect(status().isCreated());

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    @Test
    void aRetriedActivityDoesNotHitTwice() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);
        UUID requestId = UUID.randomUUID();

        run(alice, "5", requestId).andExpect(status().isCreated());
        run(alice, "5", requestId);

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    @Test
    void aTapHitsToo() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);
        mvc.perform(post("/api/me/habits").session(alice).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Run 3 km", "activityTypeCode": "RUN", "threshold": 3}
                                """))
                .andExpect(status().isCreated());
        var today = mvc.perform(get("/api/habits").session(alice)).andReturn();
        Number instanceId = JsonPath.read(today.getResponse().getContentAsString(), "$[0].instanceId");

        mvc.perform(post("/api/habits/{id}/complete", instanceId.longValue()).session(alice).with(csrf()))
                .andExpect(status().isOk());

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice))
                .andExpect(jsonPath("$.hits[0].damage").value(45));
    }

    @Test
    void aPlayerWhoLeftNoLongerHitsButTheirOldHitsStay() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        long guildId = newGuild(alice, bob);

        run(bob, "5", UUID.randomUUID());
        mvc.perform(post("/api/guilds/leave").session(bob).with(csrf())).andExpect(status().isNoContent());
        run(bob, "5", UUID.randomUUID()).andExpect(status().isCreated());

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions run(MockHttpSession player, String km, UUID requestId) throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"activityTypeCode": "RUN", "amount": %s, "clientRequestId": "%s"}
                        """.formatted(km, requestId)));
    }

    /** The first player creates the guild through the API, the others join with its code. */
    private long newGuild(MockHttpSession creator, MockHttpSession... others) throws Exception {
        var created = mvc.perform(post("/api/guilds").session(creator).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Raiders"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(created, "$.inviteCode");
        for (MockHttpSession other : others) {
            mvc.perform(post("/api/guilds/join").session(other).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"inviteCode": "%s"}
                                    """.formatted(code)))
                    .andExpect(status().isOk());
        }
        Number id = JsonPath.read(created, "$.id");
        return id.longValue();
    }

    /** Creates this week's raid through the API and returns its max HP, whichever boss it is. */
    private int maxHp(MockHttpSession member, long guildId) throws Exception {
        var raid = mvc.perform(get("/api/guilds/{id}/raid", guildId).session(member))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(raid, "$.maxHp");
    }

    private int hitCount(long guildId) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM raid_hit h JOIN raid r ON r.id = h.raid_id
                WHERE r.guild_id = :guildId
                """)
                .param("guildId", guildId)
                .query(Integer.class)
                .single();
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "h" + UUID.randomUUID().toString().substring(0, 12);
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
