package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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

/**
 * This week's raid is created on the first request and reused after that; max HP comes
 * from the member count at creation; only members see it. The guilds are set up with SQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RaidIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    record Player(long id, MockHttpSession session) { }

    /** V5 seeds no bosses yet; make sure the pool isn't empty. Harmless once real ones exist. */
    @BeforeEach
    void seedBoss() {
        jdbc.sql("""
                INSERT INTO boss (code, name, tagline, hp_per_member)
                VALUES ('TEST_BOSS', 'Test boss', 'Exists so the tests have someone to hit.', 100)
                ON CONFLICT DO NOTHING
                """).update();
    }

    @Test
    void theFirstRequestCreatesTheRaidAndTheSecondGetsTheSameOne() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        long guildId = newGuild(alice, bob);

        var first = mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.hits").isEmpty())
                .andReturn();
        Number raidId = JsonPath.read(first.getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(bob.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(raidId.longValue()));

        assertThat(raidCount(guildId)).isEqualTo(1);
    }

    @Test
    void maxHpIsHpPerMemberTimesTheMembersAtCreation() throws Exception {
        var alice = newPlayer();
        var bob = newPlayer();
        long guildId = newGuild(alice, bob);
        int expected = 2 * hpPerMemberOfTheRaidBoss(guildId, alice);

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(jsonPath("$.maxHp").value(expected))
                .andExpect(jsonPath("$.hpRemaining").value(expected));

        // A player joining mid-week doesn't change this week's boss.
        var carol = newPlayer();
        addMember(guildId, carol);
        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(carol.session()))
                .andExpect(jsonPath("$.maxHp").value(expected));
    }

    @Test
    void aPlayerWithoutAGuildGets404() throws Exception {
        long guildId = newGuild(newPlayer());
        var stranger = newPlayer();

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(stranger.session()))
                .andExpect(status().isNotFound());
        assertThat(raidCount(guildId)).isZero();
    }

    @Test
    void aMemberOfAnotherGuildGets404() throws Exception {
        long guildId = newGuild(newPlayer());
        var rival = newPlayer();
        newGuild(rival);

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(rival.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void anUnknownGuildGets404() throws Exception {
        var player = newPlayer();
        newGuild(player);

        mvc.perform(get("/api/guilds/{id}/raid", Long.MAX_VALUE).session(player.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void myRaidIsMyGuildsRaidWithTheBossAndItsVice() throws Exception {
        var alice = newPlayer();
        long guildId = newGuild(alice);

        var mine = mvc.perform(get("/api/me/raid").session(alice.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bossCode").isString())
                .andExpect(jsonPath("$.bossName").isString())
                .andExpect(jsonPath("$.bossVice").hasJsonPath())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        Number raidId = JsonPath.read(mine.getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(jsonPath("$.id").value(raidId.longValue()));
        assertThat(raidCount(guildId)).isEqualTo(1);
    }

    @Test
    void myRaidWithoutAGuildIsNoContent() throws Exception {
        mvc.perform(get("/api/me/raid").session(newPlayer().session()))
                .andExpect(status().isNoContent());
    }

    @Test
    void theWeekStartsOnMondayAtMidnightUtc() {
        // 2026-11-30 is a Monday.
        assertThat(RaidService.weekStart(at("2026-11-30T00:00:00Z"))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(RaidService.weekStart(at("2026-12-06T23:59:59Z"))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(RaidService.weekStart(at("2026-11-29T23:59:59Z"))).isEqualTo(LocalDate.of(2026, 11, 23));
    }

    // --- Helpers ------------------------------------------------------------------------------

    private static Clock at(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private long newGuild(Player... players) {
        long guildId = jdbc.sql("""
                INSERT INTO guild (name, invite_code, created_at)
                VALUES ('Test guild', :code, now())
                RETURNING id
                """)
                .param("code", UUID.randomUUID().toString().substring(0, 16))
                .query(Long.class)
                .single();
        for (Player p : players) {
            addMember(guildId, p);
        }
        return guildId;
    }

    private void addMember(long guildId, Player player) {
        jdbc.sql("INSERT INTO guild_member (user_id, guild_id, joined_at) VALUES (:userId, :guildId, now())")
                .param("userId", player.id())
                .param("guildId", guildId)
                .update();
    }

    private int raidCount(long guildId) {
        return jdbc.sql("SELECT COUNT(*) FROM raid WHERE guild_id = :guildId")
                .param("guildId", guildId)
                .query(Integer.class)
                .single();
    }

    /** Creates the raid through the API and reads its boss's HP per member, whichever boss it is. */
    private int hpPerMemberOfTheRaidBoss(long guildId, Player member) throws Exception {
        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(member.session())).andExpect(status().isOk());
        return jdbc.sql("""
                SELECT b.hp_per_member FROM raid r JOIN boss b ON b.code = r.boss_code
                WHERE r.guild_id = :guildId
                """)
                .param("guildId", guildId)
                .query(Integer.class)
                .single();
    }

    /** Registers a fresh Fighter and returns their id and a logged-in session. */
    private Player newPlayer() throws Exception {
        String username = "r" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "FIGHTER"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        long id = jdbc.sql("SELECT id FROM app_user WHERE username = :username")
                .param("username", username)
                .query(Long.class)
                .single();
        return new Player(id, (MockHttpSession) login.getRequest().getSession(false));
    }
}
