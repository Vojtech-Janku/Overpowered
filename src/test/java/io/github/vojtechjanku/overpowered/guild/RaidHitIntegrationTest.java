package io.github.vojtechjanku.overpowered.guild;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Everything a guild member does hits the guild's raid: the damage is the stat XP it paid plus
 * the better of the member's STR and INT level. A new player is level 0 everywhere, so their
 * damage is the XP: 50 for a HARD quest, 10 for an EASY habit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RaidHitIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- No hit -------------------------------------------------------------------------------

    @Test
    void aPlayerWithoutAGuildIsPaidNormallyWithoutDamage() throws Exception {
        var loner = players.register("FIGHTER");

        players.doQuest(loner, "HARD", "[\"STR\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.xp[0].amount").value(50))
                .andExpect(jsonPath("$.reward.damage").value(0));

        mvc.perform(get("/api/me/raid").session(loner.session())).andExpect(status().isNoContent());
    }

    @Test
    void aQuestPastTheDailyPayLimitDoesNotHit() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);
        for (int i = 0; i < 10; i++) {
            players.doQuest(alice, "EASY", "[\"STR\"]");
        }

        players.doQuest(alice, "HARD", "[\"STR\"]").andExpect(jsonPath("$.reward.damage").value(0));

        assertThat(hitCount(guildId)).isEqualTo(10);
    }

    // --- A hit --------------------------------------------------------------------------------

    @Test
    void aMembersQuestHitsTheRaidWithItsXpAsDamage() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);
        int maxHp = maxHp(alice, guildId);

        players.doQuest(alice, "HARD", "[\"STR\"]")
                .andExpect(jsonPath("$.reward.damage").value(50))
                .andExpect(jsonPath("$.reward.killingBlow").value(false));

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(jsonPath("$.hpRemaining").value(maxHp - 50))
                .andExpect(jsonPath("$.hits.length()").value(1))
                .andExpect(jsonPath("$.hits[0].damage").value(50))
                .andExpect(jsonPath("$.hits[0].killingBlow").value(false));
    }

    @Test
    void everyMembersActivityHits() throws Exception {
        var alice = players.register("FIGHTER");
        var bob = players.register("FIGHTER");
        long guildId = players.newGuild(alice, bob);
        int maxHp = maxHp(alice, guildId);

        players.doQuest(alice, "HARD", "[\"STR\"]");
        players.doQuest(bob, "MEDIUM", "[\"STR\"]");

        mvc.perform(get("/api/me/raid").session(bob.session()))
                .andExpect(jsonPath("$.hpRemaining").value(maxHp - 50 - 25))
                .andExpect(jsonPath("$.hits.length()").value(2));
    }

    @Test
    void theFirstActivityOfTheWeekCreatesTheRaid() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);

        players.doQuest(alice, "EASY", "[\"STR\"]");

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    @Test
    void aRepeatedCompletionDoesNotHitTwice() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);
        long questId = players.newQuest(alice, "Once", "HARD", "[\"STR\"]");

        players.completeQuest(alice, questId).andExpect(jsonPath("$.reward.damage").value(50));
        players.completeQuest(alice, questId).andExpect(jsonPath("$.reward.damage").value(50));

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    @Test
    void aTapHitsToo() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);
        var today = mvc.perform(get("/api/habits").session(alice.session())).andReturn();
        List<Number> pushUps = JsonPath.read(today.getResponse().getContentAsString(),
                "$[?(@.title == 'Do 10 push-ups')].instanceId");

        mvc.perform(post("/api/habits/{id}/complete", pushUps.getFirst().longValue())
                        .session(alice.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(10));

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(jsonPath("$.hits[0].damage").value(10));
    }

    @Test
    void aHitNamesWhatDealtItOnlyToThePlayerWhoDidIt() throws Exception {
        var alice = players.register("FIGHTER");
        var bob = players.register("FIGHTER");
        long guildId = players.newGuild(alice, bob);
        long questId = players.newQuest(alice, "Paint the fence", "HARD", "[\"STR\"]");

        players.completeQuest(alice, questId);

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(alice.session()))
                .andExpect(jsonPath("$.hits[0].title").value("Paint the fence"));
        mvc.perform(get("/api/me/raid").session(alice.session()))
                .andExpect(jsonPath("$.hits[0].title").value("Paint the fence"));
        // What Alice does is her own business: Bob isn't sent it at all, only that she hit.
        for (String raid : List.of("/api/guilds/" + guildId + "/raid", "/api/me/raid")) {
            mvc.perform(get(raid).session(bob.session()))
                    .andExpect(jsonPath("$.hits[0].damage").value(50))
                    .andExpect(content().string(not(containsString("Paint the fence"))));
        }
    }

    @Test
    void theMissionHitsTooButAPracticeDoesNot() throws Exception {
        var alice = players.register("FIGHTER");
        long guildId = players.newGuild(alice);

        mvc.perform(post("/api/missions/today/complete").session(alice.session()).with(csrf()))
                .andExpect(jsonPath("$.reward.damage").value(15));
        // A practice pays Aura, never stat XP, and a hit is only ever as strong as the stat XP.
        mvc.perform(post("/api/monastery/practice").session(alice.session()).with(csrf())
                        .contentType("application/json")
                        .content("""
                                {"kind": "BREATHING", "minutes": 5}
                                """))
                .andExpect(jsonPath("$.reward.damage").value(0));

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    // --- The level bonus ----------------------------------------------------------------------

    @Test
    void theDamageBonusIsTheBetterOfTheStrengthAndIntelligenceLevel() throws Exception {
        var warrior = players.register("FIGHTER");
        var mage = players.register("SORCERER");
        // Before joining, so these don't hit: 200 STR is level 2 for the warrior, 200 INT level 2
        // for the mage. The warrior's 50 INT is level 0: the better of the two levels counts.
        for (int i = 0; i < 4; i++) {
            players.doQuest(warrior, "HARD", "[\"STR\"]");
            players.doQuest(mage, "HARD", "[\"INT\"]");
        }
        players.doQuest(warrior, "HARD", "[\"INT\"]");
        long guildId = players.newGuild(warrior, mage);

        // A DEX quest: neither STR nor INT XP in it, the bonus comes from the levels alone.
        players.doQuest(warrior, "MEDIUM", "[\"DEX\"]").andExpect(jsonPath("$.reward.damage").value(25 + 2));
        players.doQuest(mage, "EASY", "[\"CHA\"]").andExpect(jsonPath("$.reward.damage").value(10 + 2));

        mvc.perform(get("/api/guilds/{id}/raid", guildId).session(mage.session()))
                .andExpect(jsonPath("$.hits[*].damage").value(org.hamcrest.Matchers.contains(27, 12)));
    }

    @Test
    void theLevelsAreThoseBeforeTheActivityPays() throws Exception {
        var alice = players.register("FIGHTER");
        // 50 STR is still level 0 (level 1 starts at 60).
        players.doQuest(alice, "HARD", "[\"STR\"]");
        players.newGuild(alice);

        // This quest takes STR to 100, level 1, but strikes with the level before it: 0.
        players.doQuest(alice, "HARD", "[\"STR\"]").andExpect(jsonPath("$.reward.damage").value(50));
        players.doQuest(alice, "HARD", "[\"STR\"]").andExpect(jsonPath("$.reward.damage").value(51));
    }

    @Test
    void aPlayerWhoLeftNoLongerHitsButTheirOldHitsStay() throws Exception {
        var alice = players.register("FIGHTER");
        var bob = players.register("FIGHTER");
        long guildId = players.newGuild(alice, bob);

        players.doQuest(bob, "HARD", "[\"STR\"]");
        mvc.perform(post("/api/guilds/leave").session(bob.session()).with(csrf())).andExpect(status().isNoContent());
        players.doQuest(bob, "HARD", "[\"STR\"]").andExpect(jsonPath("$.reward.damage").value(0));

        assertThat(hitCount(guildId)).isEqualTo(1);
    }

    // --- A beaten boss ------------------------------------------------------------------------

    @Test
    void aBeatenBossPaysTheSameToEveryGuildmateWhoHitIt() throws Exception {
        var alice = players.register("FIGHTER");
        var bob = players.register("FIGHTER");
        var idle = players.register("FIGHTER");
        var left = players.register("FIGHTER");
        long guildId = players.newGuild(alice, bob, idle, left);
        maxHp(alice, guildId);

        players.doQuest(alice, "EASY", "[\"STR\"]").andExpect(jsonPath("$.reward.aura").value(0));
        players.doQuest(left, "HARD", "[\"STR\"]");
        mvc.perform(post("/api/guilds/leave").session(left.session()).with(csrf())).andExpect(status().isNoContent());
        jdbc.sql("UPDATE raid SET hp_remaining = 50 WHERE guild_id = :guildId").param("guildId", guildId).update();

        // Bob's hit is the bigger one and the last one; it earns him no more than Alice's.
        players.doQuest(bob, "HARD", "[\"STR\"]")
                .andExpect(jsonPath("$.reward.killingBlow").value(true))
                .andExpect(jsonPath("$.reward.aura").value(20));
        // The boss is down: nothing more lands, and nothing more is paid.
        players.doQuest(alice, "HARD", "[\"STR\"]").andExpect(jsonPath("$.reward.aura").value(0));

        assertThat(aura(alice)).isEqualTo(20);
        assertThat(aura(bob)).isEqualTo(20);
        assertThat(aura(idle)).isZero();
        assertThat(aura(left)).isZero();
    }

    // --- Helpers ------------------------------------------------------------------------------

    private int aura(Player player) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = 'AURA'")
                .param("userId", player.id())
                .query(Integer.class)
                .single();
    }

    /** Creates this week's raid through the API and returns its max HP, whichever boss it is. */
    private int maxHp(Player member, long guildId) throws Exception {
        var raid = mvc.perform(get("/api/guilds/{id}/raid", guildId).session(member.session()))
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
