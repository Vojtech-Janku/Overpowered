package io.github.vojtechjanku.overpowered.guild;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Morale: the Charisma levels of everyone in the guild who finished something yesterday, times how
 * many they were, times half a percent, make all of the guild's hits harder today, up to 50%. An
 * EASY quest hits for 10 without it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MoraleIntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final LocalDate TODAY = LocalDate.now(PRAGUE);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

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
    void theCharismaOfThoseWhoFoughtYesterdayTimesTheirNumberRaisesEveryHit() throws Exception {
        var fighter = players.register("FIGHTER");
        var bard = players.register("BARD");
        var sorcerer = players.register("SORCERER");
        var resting = players.register("FIGHTER");
        players.newGuild(fighter, bard, sorcerer, resting);
        didSomething(fighter, "HABIT", YESTERDAY);
        didSomething(fighter, "QUEST", YESTERDAY); // the same person counts once
        didSomething(bard, "QUEST", YESTERDAY);
        didSomething(sorcerer, "MISSION", YESTERDAY);
        train(bard, 1900); // level 10
        train(sorcerer, 60); // level 1
        train(resting, 700); // level 5, but rested

        // (10 + 1 + 0) * 3 halves of a percent: 16.5, rounded up.
        assertMorale(resting, 3, 11, 17);
        // 10 raised by 17%, rounded up: also for whoever rested yesterday.
        assertThat(easyHit(resting)).isEqualTo(12);
        assertThat(easyHit(fighter)).isEqualTo(12);
    }

    @Test
    void withoutCharismaThereIsNoMorale() throws Exception {
        var fighter = players.register("FIGHTER");
        var sorcerer = players.register("SORCERER");
        players.newGuild(fighter, sorcerer);
        didSomething(fighter, "HABIT", YESTERDAY);
        didSomething(sorcerer, "HABIT", YESTERDAY);

        assertThat(JsonPath.<Object>read(raid(fighter), "$.morale")).isNull();
        assertThat(easyHit(fighter)).isEqualTo(10);
    }

    @Test
    void onlyYesterdayInThisGuildCounts() throws Exception {
        var fighter = players.register("FIGHTER");
        var practising = players.register("BARD");
        players.newGuild(fighter, practising);
        var stranger = players.register("BARD");
        players.newGuild(stranger);
        didSomething(fighter, "HABIT", TODAY);
        didSomething(fighter, "QUEST", TODAY.minusDays(2));
        didSomething(practising, "PRACTICE", YESTERDAY); // charges a skill, but isn't a hit
        didSomething(stranger, "HABIT", YESTERDAY);
        for (Player player : List.of(fighter, practising, stranger)) train(player, 170); // level 2

        assertThat(JsonPath.<Object>read(raid(fighter), "$.morale")).isNull();
        assertThat(easyHit(fighter)).isEqualTo(10);
        assertMorale(stranger, 1, 2, 1);
    }

    @Test
    void moraleStopsAtHalf() throws Exception {
        var bard = players.register("BARD");
        inHighSpirits(bard);

        assertMorale(bard, 2, 98, 50);
        assertThat(easyHit(bard)).isEqualTo(15);
    }

    /** 10 by 50% and by 25%, added together: 17.5, rounded up. One after the other it would be 19. */
    @Test
    void moraleAddsToTheShout() throws Exception {
        var bard = players.register("BARD");
        shout(bard, inHighSpirits(bard));

        assertThat(easyHit(bard)).isEqualTo(18);
    }

    /** Yesterday is each member's own. These two zones are so far apart that one of them always has another date than Prague. */
    @Test
    void yesterdayIsTheMembersOwn() throws Exception {
        String faraway = Stream.of("Pacific/Kiritimati", "Pacific/Pago_Pago")
                .filter(zone -> !LocalDate.now(ZoneId.of(zone)).equals(TODAY))
                .findFirst().orElseThrow();
        var fighter = players.register("FIGHTER");
        var traveller = players.register("BARD", faraway);
        players.newGuild(fighter, traveller);
        train(traveller, 170); // level 2
        didSomething(traveller, "HABIT", YESTERDAY);
        assertThat(JsonPath.<Object>read(raid(fighter), "$.morale")).isNull();

        didSomething(traveller, "QUEST", LocalDate.now(ZoneId.of(faraway)).minusDays(1));
        assertMorale(fighter, 1, 2, 1);
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** A guild of two whose morale is past the limit; returns its id. */
    private long inHighSpirits(Player bard) throws Exception {
        var friend = players.register("BARD");
        long guildId = players.newGuild(bard, friend);
        for (Player player : List.of(bard, friend)) {
            didSomething(player, "HABIT", YESTERDAY);
            train(player, 21_000); // level 49
        }
        return guildId;
    }

    private void assertMorale(Player viewer, int members, int charisma, int percent) throws Exception {
        String raid = raid(viewer);
        assertThat(JsonPath.<Integer>read(raid, "$.morale.members")).isEqualTo(members);
        assertThat(JsonPath.<Integer>read(raid, "$.morale.charisma")).isEqualTo(charisma);
        assertThat(JsonPath.<Integer>read(raid, "$.morale.percent")).isEqualTo(percent);
    }

    private String raid(Player player) throws Exception {
        return mvc.perform(get("/api/me/raid").session(player.session())).andReturn().getResponse().getContentAsString();
    }

    private int easyHit(Player player) throws Exception {
        String done = players.doQuest(player, "EASY", "[\"DEX\"]").andReturn().getResponse().getContentAsString();
        return JsonPath.read(done, "$.reward.damage");
    }

    /** Finishes something of that kind and moves it to {@code day}. A habit is the first of the class's own. */
    private void didSomething(Player player, String kind, LocalDate day) throws Exception {
        switch (kind) {
            case "QUEST" -> easyHit(player);
            case "HABIT" -> {
                String habits = mvc.perform(get("/api/habits").session(player.session()))
                        .andReturn().getResponse().getContentAsString();
                int instanceId = JsonPath.read(habits, "$[0].instanceId");
                mvc.perform(post("/api/habits/{id}/complete", instanceId).session(player.session()).with(csrf()))
                        .andExpect(status().isOk());
            }
            default -> jdbc.sql("""
                    INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                    VALUES (:userId, :kind, 'Something', :day, gen_random_uuid(), now())
                    """)
                    .param("userId", player.id())
                    .param("kind", kind)
                    .param("day", day)
                    .update();
        }
        jdbc.sql("UPDATE activity SET day = :day WHERE id = (SELECT MAX(id) FROM activity WHERE user_id = :userId)")
                .param("day", day)
                .param("userId", player.id())
                .update();
    }

    private void train(Player player, int charismaXp) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
                VALUES (:userId, 'CHA', :xp, 'STREAK', :day, now())
                """)
                .param("userId", player.id())
                .param("xp", charismaXp)
                .param("day", TODAY.minusDays(3))
                .update();
    }

    private void shout(Player bard, long guildId) {
        jdbc.sql("""
                WITH practice AS (
                    INSERT INTO activity (user_id, kind, title, day, client_request_id, created_at)
                    VALUES (:userId, 'PRACTICE', 'Breathing', :today, gen_random_uuid(), now()) RETURNING id),
                charge AS (
                    INSERT INTO skill_charge (activity_id, user_id, created_at)
                    SELECT id, :userId, now() FROM practice RETURNING activity_id)
                INSERT INTO skill_use (user_id, guild_id, skill_code, charge_activity_id, created_at)
                SELECT :userId, :guildId, 'INSPIRING_SHOUT', activity_id, now() FROM charge
                """)
                .param("userId", bard.id())
                .param("guildId", guildId)
                .param("today", TODAY)
                .update();
    }
}
