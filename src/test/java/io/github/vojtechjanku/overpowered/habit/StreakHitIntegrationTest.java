package io.github.vojtechjanku.overpowered.habit;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A habit hits the boss harder the longer its streak was when it was ticked: one damage for each
 * time in it, up to 5 and 2 more for each Tenacity level. An EASY habit hits for 10 without it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StreakHitIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Prague"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void aHabitWithoutAStreakHitsAsBefore() throws Exception {
        var player = inAGuild("FIGHTER");

        tick(player, readingWithAStreakOf(player, 0)).andExpect(jsonPath("$.reward.damage").value(10))
                .andExpect(jsonPath("$.reward.streakDamage").value(0));
    }

    @Test
    void eachTimeInTheStreakAddsOneDamageAndARepeatSaysTheSame() throws Exception {
        var player = inAGuild("FIGHTER");
        long instanceId = readingWithAStreakOf(player, 3);

        for (int i = 0; i < 2; i++) {
            tick(player, instanceId).andExpect(jsonPath("$.reward.damage").value(13))
                    .andExpect(jsonPath("$.reward.streakDamage").value(3));
        }
        mvc.perform(get("/api/me/raid").session(player.session())).andExpect(jsonPath("$.hits[0].damage").value(13));
    }

    @Test
    void tenacitySetsHowMuchALongStreakCanAdd() throws Exception {
        var untrained = inAGuild("FIGHTER");
        tick(untrained, readingWithAStreakOf(untrained, 40)).andExpect(jsonPath("$.reward.streakDamage").value(5));

        var tenacious = inAGuild("FIGHTER");
        train(tenacious, "TEN", 170); // level 2
        tick(tenacious, readingWithAStreakOf(tenacious, 40)).andExpect(jsonPath("$.reward.damage").value(19))
                .andExpect(jsonPath("$.reward.streakDamage").value(9));
        // Tenacity alone adds nothing to what has no streak.
        players.doQuest(tenacious, "EASY", "[\"TEN\"]").andExpect(jsonPath("$.reward.damage").value(10))
                .andExpect(jsonPath("$.reward.streakDamage").value(0));
    }

    /** The shout makes the whole hit a quarter stronger, the streak's part included: 10 + 5 become 19. */
    @Test
    void anInspiringShoutStrengthensTheStreaksPartToo() throws Exception {
        var player = players.register("FIGHTER");
        long guildId = players.newGuild(player);
        long instanceId = readingWithAStreakOf(player, 5);
        long practice = jdbc.sql("""
                INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                VALUES (:userId, 'PRACTICE', 'Breathing', :day, gen_random_uuid(), now()) RETURNING id
                """).param("userId", player.id()).param("day", TODAY).query(Long.class).single();
        jdbc.sql("INSERT INTO skill_charge (activity_id, user_id, created_at) VALUES (:practice, :userId, now())")
                .param("userId", player.id()).param("practice", practice).update();
        jdbc.sql("""
                INSERT INTO skill_use (user_id, guild_id, skill_code, charge_activity_id, created_at)
                VALUES (:userId, :guildId, 'INSPIRING_SHOUT', :practice, now())
                """).param("userId", player.id()).param("guildId", guildId).param("practice", practice).update();

        tick(player, instanceId).andExpect(jsonPath("$.reward.damage").value(19))
                .andExpect(jsonPath("$.reward.streakDamage").value(6));
    }

    // --- Physical or magical ------------------------------------------------------------------

    @Test
    void theHigherOfStrengthAndIntelligenceMakesTheHitPhysicalOrMagical() throws Exception {
        var player = inAGuild("FIGHTER");
        players.doQuest(player, "EASY", "[\"CHA\"]").andExpect(jsonPath("$.reward.magical").value(false));
        train(player, "INT", 60);
        players.doQuest(player, "EASY", "[\"STR\"]").andExpect(jsonPath("$.reward.magical").value(true));
        train(player, "STR", 170);
        players.doQuest(player, "EASY", "[\"INT\"]").andExpect(jsonPath("$.reward.magical").value(false));
    }

    @Test
    void aNewSorcerersHitsAreMagicalFromTheStart() throws Exception {
        players.doQuest(inAGuild("SORCERER"), "EASY", "[\"CHA\"]").andExpect(jsonPath("$.reward.magical").value(true));
        players.doQuest(inAGuild("BARD"), "EASY", "[\"CHA\"]").andExpect(jsonPath("$.reward.magical").value(false));
    }

    // --- Helpers ------------------------------------------------------------------------------

    private Player inAGuild(String classCode) throws Exception {
        var player = players.register(classCode);
        players.newGuild(player);
        return player;
    }

    /** An EASY habit done on that many days before today; returns today's item of it. */
    private long readingWithAStreakOf(Player player, int days) throws Exception {
        var created = mvc.perform(post("/api/me/habits").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Read", "difficulty": "EASY", "stats": ["CHA"]}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number habitId = JsonPath.read(created, "$.id");
        for (int i = 1; i <= days; i++) {
            jdbc.sql("""
                    INSERT INTO habit_instance (habit_id, user_id, period_start, status, completed_at)
                    VALUES (:habitId, :userId, :day, 'DONE', now())
                    """)
                    .param("habitId", habitId.longValue())
                    .param("userId", player.id())
                    .param("day", TODAY.minusDays(i))
                    .update();
        }
        var list = mvc.perform(get("/api/habits").session(player.session())).andReturn();
        List<Number> ids = JsonPath.read(list.getResponse().getContentAsString(), "$[?(@.title == 'Read')].instanceId");
        return ids.getFirst().longValue();
    }

    private ResultActions tick(Player player, long instanceId) throws Exception {
        return mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player.session()).with(csrf()))
                .andExpect(status().isOk());
    }

    private void train(Player player, String stat, int xp) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, :stat, :xp, 'STREAK', :day, now())
                ON CONFLICT DO NOTHING
                """)
                .param("userId", player.id())
                .param("stat", stat)
                .param("xp", xp)
                .param("day", TODAY.minusDays(stat.equals("INT") ? 1 : 2))
                .update();
    }
}
