package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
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

/**
 * Story 2: eight members hit the same boss at the same moment, each by completing a HARD quest
 * (50 damage for a new player). No hit is lost, and a boss that dies takes one killing blow.
 */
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

    @RepeatedTest(3)
    void concurrentHitsAddUpToCorrectTotalDamage() throws Exception {
        var players = preparePlayers();
        var guildId = prepareGuild(players);

        jdbc.sql("""
            UPDATE raid SET max_hp = 10000, hp_remaining = 10000 WHERE guild_id = :guildId
        """).param("guildId", guildId).update();
        var quests = prepareQuests(players);

        try (var pool = Executors.newFixedThreadPool(players.size())) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                var player = players.get(i);
                long questId = quests.get(i);
                futures.add(pool.submit(() -> {
                    start.await();                       // everyone waits here
                    var result = complete(player, questId);
                    return result.andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();                           // release all threads together
            for (var f : futures) assertThat(f.get()).isEqualTo(200);  // rethrows anything a thread threw
            assertThat(hitCount(guildId)).isEqualTo(8);
            
            int hpRemaining = jdbc.sql("SELECT hp_remaining FROM raid WHERE guild_id = :guildId")
                .param("guildId", guildId).query(Integer.class).single();
            assertThat(hpRemaining).isEqualTo(10000 - 50 * 8);
        }
    }


    @RepeatedTest(3)
    void concurrentHitsKillingBossGenerateExactlyOneKillingBlow() throws Exception {
        var players = preparePlayers();
        var guildId = prepareGuild(players);

        // Seven hits of 50 bring 350 HP to exactly 0; the eighth finds the boss dead.
        jdbc.sql("""
            UPDATE raid SET max_hp = 350, hp_remaining = 350 WHERE guild_id = :guildId
        """).param("guildId", guildId).update();
        var quests = prepareQuests(players);

        try (var pool = Executors.newFixedThreadPool(players.size())) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                var player = players.get(i);
                long questId = quests.get(i);
                futures.add(pool.submit(() -> {
                    start.await();                       // everyone waits here
                    var result = complete(player, questId);
                    return result.andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();                           // release all threads together
            for (var f : futures) assertThat(f.get()).isEqualTo(200);  // rethrows anything a thread threw
            assertThat(hitCount(guildId)).isEqualTo(7);
            
            int hpRemaining = jdbc.sql("SELECT hp_remaining FROM raid WHERE guild_id = :guildId")
                .param("guildId", guildId).query(Integer.class).single();
            assertThat(hpRemaining).isEqualTo(0);

            assertThat(jdbc.sql("""
                SELECT COUNT(*) FROM raid_hit h JOIN raid r ON r.id = h.raid_id
                WHERE r.guild_id = :guildId AND h.killing_blow IS TRUE
                """)
                .param("guildId", guildId).query(Integer.class).single()).isEqualTo(1);

            assertThat(jdbc.sql("""
                SELECT COUNT(*) FROM xp_event xpe JOIN guild_member gm ON xpe.user_id = gm.user_id
                WHERE gm.guild_id = :guildId AND xpe.source = 'BOSS_DEFEATED'
                """)
                .param("guildId", guildId).query(Integer.class).single()).isEqualTo(7);
        }
    }

    /**
     * The killing blow pays guildmates who are in the middle of a hit of their own: they hold
     * their own row's lock and wait for the boss, which the killer holds. Nobody may end up
     * waiting in a circle, and everyone is paid exactly once.
     */
    @RepeatedTest(3)
    void aBeatenBossPaysGuildmatesWhoAreHittingAtThatMoment() throws Exception {
        var players = preparePlayers();
        var guildId = prepareGuild(players);
        jdbc.sql("UPDATE raid SET max_hp = 550, hp_remaining = 550 WHERE guild_id = :guildId")
                .param("guildId", guildId).update();
        // Everyone has hit once: 8 x 50. Then all eight go for the last 150 HP at once.
        var first = prepareQuests(players);
        for (int i = 0; i < players.size(); i++) {
            complete(players.get(i), first.get(i)).andExpect(status().isOk());
        }
        var second = prepareQuests(players);

        try (var pool = Executors.newFixedThreadPool(players.size())) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                var player = players.get(i);
                long questId = second.get(i);
                futures.add(pool.submit(() -> {
                    start.await();
                    return complete(player, questId).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (var f : futures) assertThat(f.get()).isEqualTo(200);
        }

        assertThat(hitCount(guildId)).isEqualTo(11);
        List<Integer> paid = jdbc.sql("""
                SELECT COALESCE((SELECT SUM(e.amount) FROM xp_event e
                                 WHERE e.user_id = m.user_id AND e.stat = 'AURA'), 0)
                FROM guild_member m WHERE m.guild_id = :guildId
                """)
                .param("guildId", guildId).query(Integer.class).list();
        assertThat(paid).hasSize(8).containsOnly(20);
    }

    ////------------- Helpers
    
    private List<MockHttpSession> preparePlayers() throws Exception {
        List<MockHttpSession> players = new ArrayList<>();
        for ( int i = 0; i < 8; i++) {
            players.add(newPlayer());
        }
        return players;
    }

    private long prepareGuild(List<MockHttpSession> players) throws Exception {
        var guildId = newGuild(players);
        maxHp(players.getFirst(), guildId);
        return guildId;
    }

    /** Registers a fresh Fighter and returns a logged-in session for them. */
    private MockHttpSession newPlayer() throws Exception {
        String username = "h" + UUID.randomUUID().toString().substring(0, 12);
        mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username": "%1$s", "password": "long enough", "email": "%1$s@example.com", "displayName": "Player",
                                 "timezone": "Europe/Prague", "classCode": "FIGHTER"}
                                """.formatted(username)))
                .andExpect(status().isCreated());

        var login = mvc.perform(formLogin("/login").user(username).password("long enough")).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    /** The first player creates the guild through the API, the others join with its code. */
    private long newGuild(List<MockHttpSession> members) throws Exception {
        var creator = members.getFirst();
        var created = mvc.perform(post("/api/guilds").session(creator).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Raiders"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(created, "$.inviteCode");
        for (MockHttpSession other : members) {
            if (other == creator) continue;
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

    /** One HARD Strength quest per player, created before the race starts. */
    private List<Long> prepareQuests(List<MockHttpSession> players) throws Exception {
        List<Long> quests = new ArrayList<>();
        for (var player : players) {
            var created = mvc.perform(post("/api/me/quests").session(player).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title": "Hit the boss", "difficulty": "HARD", "stats": ["STR"]}
                                    """))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            Number id = JsonPath.read(created, "$.id");
            quests.add(id.longValue());
        }
        return quests;
    }

    private ResultActions complete(MockHttpSession player, long questId) throws Exception {
        return mvc.perform(post("/api/me/quests/{id}/complete", questId).session(player).with(csrf()));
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
