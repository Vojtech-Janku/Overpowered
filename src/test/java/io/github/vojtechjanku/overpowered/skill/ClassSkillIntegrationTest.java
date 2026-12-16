package io.github.vojtechjanku.overpowered.skill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.progression.LevelCurve;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Class skills against a real Postgres: one skill per class, charged by the Aura the player gains
 * since the last use. Aura is put in by SQL, as events on past days, so a test charges a skill
 * without playing for days.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClassSkillIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- The charge ---------------------------------------------------------------------------

    @Test
    void eachClassHasItsSkill() throws Exception {
        Map<String, String> skills = Map.of(
                "FIGHTER", "DEVASTATING_BLOW",
                "SORCERER", "ASTRAL_BOLT",
                "BARD", "INSPIRING_SHOUT");
        for (var entry : skills.entrySet()) {
            skill(players.register(entry.getKey()))
                    .andExpect(jsonPath("$.code").value(entry.getValue()))
                    .andExpect(jsonPath("$.full").value(20));
        }
    }

    @Test
    void theSkillChargesWithAuraGainedAndLossesDoNotDrainIt() throws Exception {
        var player = players.register("FIGHTER");
        long gained = auraGained(player);
        assertThat(gained).isLessThan(5);

        skill(player)
                .andExpect(jsonPath("$.charge").value(gained))
                .andExpect(jsonPath("$.ready").value(false));

        aura(player, "PERFECT_DAY", 10, 1);
        skill(player).andExpect(jsonPath("$.charge").value(gained + 10));

        aura(player, "MISSED_DAY", -5, 2);
        skill(player).andExpect(jsonPath("$.charge").value(gained + 10));

        aura(player, "PERFECT_DAY", 15, 3);
        skill(player)
                .andExpect(jsonPath("$.charge").value(20))
                .andExpect(jsonPath("$.ready").value(true));
    }

    /**
     * A guildmate's kudos is written by their request, not the player's, so its row can take its
     * number before the player's own Aura and still appear after the skill is used. It must charge
     * the next use all the same. The test takes the row's number first and writes it last.
     */
    @Test
    void aKudosThatLandsLateStillCharges() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        long lateId = jdbc.sql("SELECT nextval(pg_get_serial_sequence('xp_event', 'id'))")
                .query(Long.class)
                .single();
        charge(fighter, 20);
        use(fighter).andExpect(status().isOk());

        jdbc.sql("""
                        INSERT INTO xp_event (id, user_id, stat, amount, source, period_start, created_at)
                        OVERRIDING SYSTEM VALUE
                        VALUES (:id, :userId, 'AURA', 1, 'PERFECT_DAY', :day, now())
                        """)
                .param("id", lateId)
                .param("userId", fighter.id())
                .param("day", LocalDate.now().minusDays(freshDay++))
                .update();

        skill(fighter).andExpect(jsonPath("$.charge").value(1));
    }

    // --- Damage skills ------------------------------------------------------------------------

    @Test
    void devastatingBlowHitsTheRaidScaledByStrength() throws Exception {
        damageSkillScalesWith("FIGHTER", "STR", "DEVASTATING_BLOW");
    }

    @Test
    void astralBoltScalesWithIntelligence() throws Exception {
        damageSkillScalesWith("SORCERER", "INT", "ASTRAL_BOLT");
    }

    @Test
    void anUnchargedSkillCannotBeUsed() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter, 19 - (int) auraGained(fighter));

        use(fighter).andExpect(status().isConflict());

        assertThat(skillHits(fighter)).isZero();
    }

    @Test
    void aChargeHoldsOneUse() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter, 20);
        charge(fighter, 20);

        use(fighter).andExpect(status().isOk());
        use(fighter).andExpect(status().isConflict());

        assertThat(skillHits(fighter)).isEqualTo(1);
    }

    /** A double tap, or a retry racing its original: several uses of one charge at the same moment. */
    @RepeatedTest(3)
    void usesAtOnceSpendTheChargeOnce() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter, 20);
        raid(fighter);

        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(8)) {
            var start = new CountDownLatch(1);
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return use(fighter).andReturn().getResponse();
                }));
            }
            start.countDown();
            for (var future : futures) {
                statuses.add(future.get().getStatus());
            }
        }

        assertThat(statuses).containsOnlyOnce(200).filteredOn(code -> code != 200).containsOnly(409);
        assertThat(skillHits(fighter)).isEqualTo(1);
    }

    /** The database's own guard: a second use can't record the charge the first one spent. */
    @Test
    void aChargeIsRecordedOnce() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter, 20);
        use(fighter).andExpect(status().isOk());

        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO skill_use (user_id, guild_id, skill_code, aura_gained, created_at)
                        SELECT user_id, guild_id, skill_code, aura_gained, now() FROM skill_use
                        WHERE user_id = :userId
                        """)
                .param("userId", fighter.id())
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aSkillNeedsAGuildAndAnActiveRaid() throws Exception {
        var loner = players.register("FIGHTER");
        charge(loner, 20);
        use(loner).andExpect(status().isConflict());
        skill(loner).andExpect(jsonPath("$.ready").value(true));

        var fighter = players.register("FIGHTER");
        long guildId = players.newGuild(fighter);
        charge(fighter, 20);
        raid(fighter);
        jdbc.sql("UPDATE raid SET hp_remaining = 0, status = 'DEFEATED' WHERE guild_id = :guildId")
                .param("guildId", guildId)
                .update();

        use(fighter).andExpect(status().isConflict());
        assertThat(skillHits(fighter)).isZero();
    }

    @Test
    void aSkillCanLandTheKillingBlow() throws Exception {
        var fighter = players.register("FIGHTER");
        long guildId = players.newGuild(fighter);
        charge(fighter, 20);
        raid(fighter);
        jdbc.sql("UPDATE raid SET hp_remaining = 5 WHERE guild_id = :guildId")
                .param("guildId", guildId)
                .update();

        use(fighter)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.killingBlow").value(true))
                .andExpect(jsonPath("$.reward.aura").value(20));

        long killingBlows = jdbc.sql("""
                        SELECT COUNT(*) FROM xp_event e
                        JOIN skill_use s ON s.id = e.skill_use_id
                        WHERE e.user_id = :userId AND e.source = 'KILLING_BLOW' AND e.amount = 20
                        """)
                .param("userId", fighter.id())
                .query(Long.class)
                .single();
        assertThat(killingBlows).isEqualTo(1);
        assertThat(JsonPath.<String>read(raid(fighter), "$.status")).isEqualTo("DEFEATED");
    }

    // --- Inspiring Shout -----------------------------------------------------------------------

    @Test
    void inspiringShoutRaisesEveryHitInTheGuildFor24Hours() throws Exception {
        var bard = players.register("BARD");
        var fighter = players.register("FIGHTER");
        players.newGuild(bard, fighter);
        var outsider = players.register("FIGHTER");
        players.newGuild(outsider);
        int d = easyStrHit(fighter);
        assertThat(d).isEqualTo(10);
        charge(bard, 20);

        use(bard)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(0));

        String raid = raid(fighter);
        assertThat(JsonPath.<String>read(raid, "$.buff.displayName")).isEqualTo(displayName(bard));
        assertThat(JsonPath.<Integer>read(raid, "$.buff.percent")).isEqualTo(25);
        Instant until = OffsetDateTime.parse(JsonPath.<String>read(raid, "$.buff.until")).toInstant();
        assertThat(Duration.between(Instant.now(), until)).isBetween(Duration.ofHours(23), Duration.ofHours(24));

        int before = JsonPath.read(raid, "$.hpRemaining");
        assertThat(easyStrHit(fighter)).isEqualTo(13);
        assertThat(JsonPath.<Integer>read(raid(fighter), "$.hpRemaining")).isEqualTo(before - 13);
        assertThat(easyStrHit(outsider)).isEqualTo(d);

        jdbc.sql("""
                        UPDATE skill_use SET created_at = created_at - interval '25 hours'
                        WHERE user_id = :userId
                        """)
                .param("userId", bard.id())
                .update();
        assertThat(easyStrHit(fighter)).isEqualTo(d);
        assertThat(JsonPath.<Object>read(raid(fighter), "$.buff")).isNull();
    }

    @Test
    void aSecondShoutRestartsTheBuffWithoutStacking() throws Exception {
        var bard = players.register("BARD");
        var fighter = players.register("FIGHTER");
        players.newGuild(bard, fighter);
        charge(bard, 20);
        use(bard).andExpect(status().isOk());
        jdbc.sql("UPDATE skill_use SET created_at = created_at - interval '10 hours' WHERE user_id = :userId")
                .param("userId", bard.id())
                .update();
        Instant firstUntil = OffsetDateTime.parse(JsonPath.<String>read(raid(fighter), "$.buff.until")).toInstant();
        charge(bard, 20);

        use(bard).andExpect(status().isOk());

        Instant secondUntil = OffsetDateTime.parse(JsonPath.<String>read(raid(fighter), "$.buff.until")).toInstant();
        assertThat(Duration.between(firstUntil, secondUntil)).isGreaterThan(Duration.ofHours(9));
        assertThat(easyStrHit(fighter)).isEqualTo(13);
    }

    @Test
    void theShoutRaisesSkillHitsToo() throws Exception {
        var bard = players.register("BARD");
        var fighter = players.register("FIGHTER");
        players.newGuild(bard, fighter);
        charge(bard, 20);
        use(bard).andExpect(status().isOk());
        charge(fighter, 20);
        assertThat(LevelCurve.of(players.totalXp(fighter, "STR")).level()).isZero();

        use(fighter)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(25));
    }

    // --- Login --------------------------------------------------------------------------------

    @Test
    void skillsNeedALogin() throws Exception {
        mvc.perform(get("/api/me/skill")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/skill").with(csrf())).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    /**
     * Charges and uses the class's damage skill twice: once at the class's starting level of the
     * stat, then after two HARD quests in that stat have raised it.
     */
    private void damageSkillScalesWith(String classCode, String stat, String skillCode) throws Exception {
        var player = players.register(classCode);
        players.newGuild(player);
        charge(player, 20);

        int expected = 20 + 10 * LevelCurve.of(players.totalXp(player, stat)).level();
        int before = JsonPath.read(raid(player), "$.hpRemaining");

        use(player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(expected))
                .andExpect(jsonPath("$.skill.charge").value(0))
                .andExpect(jsonPath("$.skill.ready").value(false));

        String raid = raid(player);
        assertThat(JsonPath.<Integer>read(raid, "$.hpRemaining")).isEqualTo(before - expected);
        assertThat(JsonPath.<String>read(raid, "$.hits[-1].skillCode")).isEqualTo(skillCode);

        players.doQuest(player, "HARD", "[\"%s\"]".formatted(stat)).andExpect(status().isOk());
        players.doQuest(player, "HARD", "[\"%s\"]".formatted(stat)).andExpect(status().isOk());
        int level = LevelCurve.of(players.totalXp(player, stat)).level();
        assertThat(level).isEqualTo(1);
        charge(player, 20);

        use(player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(30));
    }

    private ResultActions use(Player player) throws Exception {
        return mvc.perform(post("/api/me/skill").session(player.session()).with(csrf()));
    }

    /** The guild's raid as JSON; the first call this week creates it. */
    private String raid(Player player) throws Exception {
        return mvc.perform(get("/api/me/raid").session(player.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** An EASY STR quest; returns the damage it dealt. */
    private int easyStrHit(Player player) throws Exception {
        String body = players.doQuest(player, "EASY", "[\"STR\"]")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reward.damage");
    }

    private String displayName(Player player) {
        return jdbc.sql("SELECT display_name FROM app_user WHERE id = :id")
                .param("id", player.id())
                .query(String.class)
                .single();
    }

    private int freshDay = 10;

    /** Aura gained on a day no other test event uses, so the unique day index never clashes. */
    private void charge(Player player, int amount) {
        aura(player, "PERFECT_DAY", amount, freshDay++);
    }

    private long skillHits(Player player) {
        return jdbc.sql("SELECT COUNT(*) FROM raid_hit WHERE user_id = :userId AND skill_use_id IS NOT NULL")
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }

    private ResultActions skill(Player player) throws Exception {
        return mvc.perform(get("/api/me/skill").session(player.session())).andExpect(status().isOk());
    }

    /** An Aura event on a past day: {@code daysAgo} must differ per source, as the day is unique. */
    private void aura(Player player, String source, int amount, int daysAgo) {
        jdbc.sql("""
                        INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                        VALUES (:userId, 'AURA', :amount, :source, :day, now())
                        """)
                .param("userId", player.id())
                .param("amount", amount)
                .param("source", source)
                .param("day", LocalDate.now().minusDays(daysAgo))
                .update();
    }

    private long auraGained(Player player) {
        return jdbc.sql("""
                        SELECT COALESCE(SUM(amount), 0) FROM xp_event
                        WHERE user_id = :userId AND stat = 'AURA' AND amount > 0
                        """)
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }
}
