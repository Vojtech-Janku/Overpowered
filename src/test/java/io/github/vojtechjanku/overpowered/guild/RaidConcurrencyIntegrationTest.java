package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public class RaidConcurrencyIntegrationTest {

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



    @Test
    void concurrentHitsAddUpToCorrectTotalDamage() throws Exception {

    }


    @Test
    void concurrentHitsKillingBossGenerateExactlyOneKillingBlow() throws Exception {

    }

    ////------------- Helpers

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

    private ResultActions run(MockHttpSession player, String km, UUID requestId) throws Exception {
        return mvc.perform(post("/api/activities").session(player).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"activityTypeCode": "RUN", "amount": %s, "clientRequestId": "%s"}
                        """.formatted(km, requestId)));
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
}
