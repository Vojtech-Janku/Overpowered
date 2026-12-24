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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Class skills against a real Postgres: one skill per class, charged by the day's first exercise
 * in the Monastery. A test that needs more than one charge puts them in by SQL, as practices on past
 * days, so it doesn't wait a day between them.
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
                    .andExpect(jsonPath("$.charge").doesNotExist())
                    .andExpect(jsonPath("$.full").doesNotExist());
        }
    }

    @Test
    void theDaysFirstPracticeChargesTheSkill() throws Exception {
        var player = players.register("FIGHTER");
        skill(player)
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.practicedToday").value(false));

        practice(player, "BREATHING", 1).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(true));

        skill(player)
                .andExpect(jsonPath("$.ready").value(true))
                .andExpect(jsonPath("$.practicedToday").value(true));
    }

    /**
     * After a use the page says when the skill can charge again: today, if the player hasn't
     * practised yet; tomorrow, if today's practice gave the charge just spent.
     */
    @Test
    void afterAUseTheSkillTellsWhetherItCanChargeToday() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter); // a past day's practice
        use(fighter)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skill.ready").value(false))
                .andExpect(jsonPath("$.skill.practicedToday").value(false));

        practice(fighter, "BREATHING", 1).andExpect(status().isOk());
        use(fighter)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skill.ready").value(false))
                .andExpect(jsonPath("$.skill.practicedToday").value(true));
    }

    @Test
    void auraNoLongerChargesTheSkill() throws Exception {
        var player = players.register("FIGHTER");

        aura(player, "PERFECT_DAY", 50, 1);

        skill(player).andExpect(jsonPath("$.ready").value(false));
    }

    /** A second practice that day pays nothing, so it brings no second charge. */
    @Test
    void laterPracticesThatDayAddNothing() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        practice(fighter, "BREATHING", 1).andExpect(status().isOk());
        use(fighter).andExpect(status().isOk());

        practice(fighter, "WALL", 5).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(false));

        skill(fighter).andExpect(jsonPath("$.ready").value(false));
        use(fighter).andExpect(status().isConflict());
    }

    /** Practices done before the Monastery charged anything left no charge behind. */
    @Test
    void practicesFromBeforeTheUpdateDoNotCharge() throws Exception {
        var player = players.register("FIGHTER");

        practiceDay(player);

        skill(player).andExpect(jsonPath("$.ready").value(false));
    }

    /** No guild, no boss: the charge stays until there is something to use it on. */
    @Test
    void aChargeWaitsForAGuild() throws Exception {
        var loner = players.register("FIGHTER");
        practice(loner, "BREATHING", 1).andExpect(status().isOk());

        use(loner).andExpect(status().isConflict());
        skill(loner).andExpect(jsonPath("$.ready").value(true));

        players.newGuild(loner);
        raid(loner);
        use(loner).andExpect(status().isOk());
        skill(loner).andExpect(jsonPath("$.ready").value(false));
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
        raid(fighter);

        use(fighter).andExpect(status().isConflict());

        assertThat(skillHits(fighter)).isZero();
    }

    @Test
    void aChargeHoldsOneUse() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter);
        charge(fighter);

        use(fighter).andExpect(status().isOk());
        use(fighter).andExpect(status().isConflict());

        assertThat(skillHits(fighter)).isEqualTo(1);
    }

    /** A double tap, or a retry racing its original: several uses of one charge at the same moment. */
    @RepeatedTest(3)
    void usesAtOnceSpendTheChargeOnce() throws Exception {
        var fighter = players.register("FIGHTER");
        players.newGuild(fighter);
        charge(fighter);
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
        charge(fighter);
        use(fighter).andExpect(status().isOk());

        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO skill_use (user_id, guild_id, skill_code, charge_activity_id, created_at)
                        SELECT user_id, guild_id, skill_code, charge_activity_id, now() FROM skill_use
                        WHERE user_id = :userId
                        """)
                .param("userId", fighter.id())
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aSkillNeedsAGuildAndAnActiveRaid() throws Exception {
        var loner = players.register("FIGHTER");
        charge(loner);
        use(loner).andExpect(status().isConflict());
        skill(loner).andExpect(jsonPath("$.ready").value(true));

        var fighter = players.register("FIGHTER");
        long guildId = players.newGuild(fighter);
        charge(fighter);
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
        charge(fighter);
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
                        WHERE e.user_id = :userId AND e.source = 'BOSS_DEFEATED' AND e.amount = 20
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
        charge(bard);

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
        charge(bard);
        use(bard).andExpect(status().isOk());
        jdbc.sql("UPDATE skill_use SET created_at = created_at - interval '10 hours' WHERE user_id = :userId")
                .param("userId", bard.id())
                .update();
        Instant firstUntil = OffsetDateTime.parse(JsonPath.<String>read(raid(fighter), "$.buff.until")).toInstant();
        charge(bard);

        use(bard).andExpect(status().isOk());

        Instant secondUntil = OffsetDateTime.parse(JsonPath.<String>read(raid(fighter), "$.buff.until")).toInstant();
        assertThat(Duration.between(firstUntil, secondUntil)).isGreaterThan(Duration.ofHours(9));
        assertThat(easyStrHit(fighter)).isEqualTo(13);
    }

    @Test
    void theShoutSpendsTheChargeToo() throws Exception {
        var bard = players.register("BARD");
        players.newGuild(bard);
        raid(bard);
        charge(bard);

        use(bard)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skill.ready").value(false));

        skill(bard).andExpect(jsonPath("$.ready").value(false));
        use(bard).andExpect(status().isConflict());
    }

    @Test
    void theShoutRaisesSkillHitsToo() throws Exception {
        var bard = players.register("BARD");
        var fighter = players.register("FIGHTER");
        players.newGuild(bard, fighter);
        charge(bard);
        use(bard).andExpect(status().isOk());
        charge(fighter);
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
        charge(player);

        int expected = 20 + 10 * LevelCurve.of(players.totalXp(player, stat)).level();
        int before = JsonPath.read(raid(player), "$.hpRemaining");

        use(player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.damage").value(expected))
                .andExpect(jsonPath("$.skill.ready").value(false));

        String raid = raid(player);
        assertThat(JsonPath.<Integer>read(raid, "$.hpRemaining")).isEqualTo(before - expected);
        assertThat(JsonPath.<String>read(raid, "$.hits[-1].skillCode")).isEqualTo(skillCode);
        assertThat(JsonPath.<String>read(raid, "$.hits[-1].title")).isNull();

        players.doQuest(player, "HARD", "[\"%s\"]".formatted(stat)).andExpect(status().isOk());
        players.doQuest(player, "HARD", "[\"%s\"]".formatted(stat)).andExpect(status().isOk());
        int level = LevelCurve.of(players.totalXp(player, stat)).level();
        assertThat(level).isEqualTo(1);
        charge(player);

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

    /**
     * A charge, as the day's first practice leaves one: a practice on a past day no other test
     * row uses (a practice's day is unique), and its charge, recorded now.
     */
    private void charge(Player player) {
        long activityId = practiceDay(player);
        jdbc.sql("INSERT INTO skill_charge (activity_id, user_id, created_at) VALUES (:activityId, :userId, now())")
                .param("activityId", activityId)
                .param("userId", player.id())
                .update();
    }

    /** A practice on a fresh past day and nothing more: what a practice before the update left. */
    private long practiceDay(Player player) {
        return jdbc.sql("""
                        INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                        VALUES (:userId, 'PRACTICE', 'Breathing, 1 min', :day, gen_random_uuid(), now())
                        RETURNING id
                        """)
                .param("userId", player.id())
                .param("day", LocalDate.now().minusDays(freshDay++))
                .query(Long.class)
                .single();
    }

    /** A real practice in the Monastery, through its endpoint. */
    private ResultActions practice(Player player, String kind, int minutes) throws Exception {
        return mvc.perform(post("/api/monastery/practice").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"kind": "%s", "minutes": %d}
                        """.formatted(kind, minutes)));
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
}
