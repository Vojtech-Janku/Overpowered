package io.github.vojtechjanku.overpowered.petrification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;
import io.github.vojtechjanku.overpowered.habit.DailyResetJob;
import io.github.vojtechjanku.overpowered.quest.QuestlineDeadlineJob;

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

/**
 * Petrification: a player who takes a break turns to stone. Nothing can be done and nothing can be
 * lost until the last day of it, that day included. Every player here is a Fighter in Prague with
 * the two starter habits, due every day; Nov 23, 2026 is a Monday.
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class PetrificationIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.parse("2026-11-23");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    DailyResetJob dailyReset;

    @Autowired
    QuestlineDeadlineJob questlineDeadlines;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        clock.set(noon(MONDAY));
        players = new TestPlayers(mvc, jdbc);
    }

    @Test
    void theStoneLastsThroughItsLastDay() throws Exception {
        var player = players.register("FIGHTER");
        petrify(player, MONDAY.plusDays(3), "The cello concert.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.until").value("2026-11-26"))
                .andExpect(jsonPath("$.reason").value("The cello concert."));

        liveUntil(MONDAY.plusDays(3));
        view(player).andExpect(jsonPath("$.until").value("2026-11-26"));
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.petrifiedUntil").value("2026-11-26"));

        liveUntil(MONDAY.plusDays(4));
        view(player).andExpect(jsonPath("$.until").value(nullValue()));
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.petrifiedUntil").value(nullValue()));
        tick(player).andExpect(status().isOk());
    }

    @Test
    void theLastDayIsFromTodayToTwoWeeksAhead() throws Exception {
        view(players.register("FIGHTER"))
                .andExpect(jsonPath("$.today").value("2026-11-23"))
                .andExpect(jsonPath("$.latest").value("2026-12-07"));

        petrify(players.register("FIGHTER"), MONDAY.minusDays(1), "Back.").andExpect(status().isBadRequest());
        petrify(players.register("FIGHTER"), MONDAY.plusDays(15), "Back.").andExpect(status().isBadRequest());
        petrify(players.register("FIGHTER"), MONDAY, "Back.").andExpect(status().isCreated());
        petrify(players.register("FIGHTER"), MONDAY.plusDays(14), "Back.").andExpect(status().isCreated());
    }

    @Test
    void itTakesAReason() throws Exception {
        var player = players.register("FIGHTER");
        petrify(player, MONDAY.plusDays(1), "   ").andExpect(status().isBadRequest());
        petrify(player, MONDAY.plusDays(1), "x".repeat(201)).andExpect(status().isBadRequest());
        view(player).andExpect(jsonPath("$.until").value(nullValue()));
    }

    @Test
    void aStatueCannotBePetrifiedAgain() throws Exception {
        var player = players.register("FIGHTER");
        petrify(player, MONDAY.plusDays(1), "Back.").andExpect(status().isCreated());
        petrify(player, MONDAY.plusDays(9), "Later.").andExpect(status().isConflict());
        view(player).andExpect(jsonPath("$.until").value("2026-11-24"));
    }

    @Test
    void aStatueCanDoNothingThatPays() throws Exception {
        var player = players.register("FIGHTER");
        var guildmate = players.register("BARD");
        players.newGuild(player, guildmate);
        long quest = players.newQuest(player, "Fix the bike", "EASY", "[\"STR\"]");
        long theirs = players.newQuest(guildmate, "Swim a kilometre", "EASY", "[\"STR\"]");
        // Gold for the stake.
        for (int i = 0; i < 5; i++) {
            players.doQuest(guildmate, "HARD", "[\"CHA\"]").andExpect(status().isOk());
        }
        send(guildmate, "/api/me/quests/%d/wager".formatted(theirs)).andExpect(status().is2xxSuccessful());
        long wager = jdbc.sql("SELECT id FROM wager WHERE quest_id = :id").param("id", theirs)
                .query(Long.class).single();
        send(player, "/api/monastery/practice", """
                {"kind": "BREATHING", "minutes": 1}
                """).andExpect(status().isOk());
        long questline = questline(player, MONDAY.plusDays(1));

        clock.set(noon(MONDAY.plusDays(2)));
        dailyReset.resetUsers();
        tick(player).andExpect(status().isOk());
        petrify(player, MONDAY.plusDays(5), "Back.").andExpect(status().isCreated());

        clock.set(noon(MONDAY.plusDays(3)));
        dailyReset.resetUsers();
        var petrified = jsonPath("$.detail").value("You are petrified");
        long xp = players.totalXp(player, "STR");
        long aura = players.totalXp(player, "AURA");
        long gold = players.gold(player);
        tick(player).andExpect(petrified);
        players.completeQuest(player, quest).andExpect(petrified);
        send(player, "/api/missions/today/complete").andExpect(petrified);
        send(player, "/api/monastery/practice", """
                {"kind": "BREATHING", "minutes": 1}
                """).andExpect(petrified);
        send(player, "/api/me/skill").andExpect(petrified);
        send(player, "/api/me/quests/%d/wager".formatted(quest)).andExpect(petrified);
        send(player, "/api/wagers/%d/complete".formatted(wager)).andExpect(petrified);
        send(player, "/api/me/questlines/%d/fail".formatted(questline)).andExpect(petrified);
        send(player, "/api/me/questlines/%d/finish".formatted(questline)).andExpect(petrified);
        assertThat(players.totalXp(player, "STR")).isEqualTo(xp);
        assertThat(players.totalXp(player, "AURA")).isEqualTo(aura);
        assertThat(players.gold(player)).isEqualTo(gold);
    }

    @Test
    void aStatueCanStillFlexAndGiveKudos() throws Exception {
        var player = players.register("FIGHTER");
        var guildmate = players.register("BARD");
        players.newGuild(player, guildmate);
        String flex = send(guildmate, "/api/flexes", """
                {"text": "Ran a marathon."}
                """).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        petrify(player, MONDAY.plusDays(5), "Back.").andExpect(status().isCreated());

        send(player, "/api/flexes", """
                {"text": "The view from the hut."}
                """).andExpect(status().isCreated());
        send(player, "/api/flexes/%d/kudos".formatted(((Number) JsonPath.read(flex, "$.id")).longValue()))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void aBreakIsNoFallAndTheStreakGoesOnAfterIt() throws Exception {
        var player = players.register("FIGHTER");
        tickAll(player);
        liveUntil(MONDAY.plusDays(1));
        petrify(player, MONDAY.plusDays(4), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(5));

        assertThat(auraEvents(player, "MISSED_DAY")).isEmpty();
        assertThat(jdbc.sql("""
                        SELECT DISTINCT status FROM habit_instance
                        WHERE user_id = :id AND period_start BETWEEN :from AND :until
                        """)
                .param("id", player.id())
                .param("from", MONDAY.plusDays(1))
                .param("until", MONDAY.plusDays(4))
                .query(String.class).list()).containsExactly("SKIPPED");
        assertThat(streaks(player)).containsExactly(1, 1);
        tickAll(player);
        assertThat(streaks(player)).containsExactly(2, 2);
    }

    /** What was done that day before turning to stone still counts, and what wasn't is not held against the player. */
    @Test
    void aDayHalfDoneBeforeTheStoneKeepsBothStreaks() throws Exception {
        var player = players.register("FIGHTER");
        tickAll(player);
        liveUntil(MONDAY.plusDays(1));
        tick(player).andExpect(status().isOk());
        petrify(player, MONDAY.plusDays(1), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(2));

        assertThat(streaks(player)).containsExactlyInAnyOrder(1, 2);
        assertThat(auraEvents(player, "PERFECT_DAY")).containsExactly(10);
    }

    @Test
    void aDayMissedBeforeTheStoneIsStillAFall() throws Exception {
        var player = players.register("FIGHTER");
        players.hasAura(player, 50);
        // The job has not closed Monday yet when the player goes in on Tuesday.
        clock.set(noon(MONDAY.plusDays(1)));
        petrify(player, MONDAY.plusDays(3), "Back.").andExpect(status().isCreated());
        dailyReset.resetUsers();
        liveUntil(MONDAY.plusDays(4));

        assertThat(auraEvents(player, "MISSED_DAY")).containsExactly(-5);
    }

    @Test
    void theDayAfterTheStoneIsAnOrdinaryDay() throws Exception {
        var player = players.register("FIGHTER");
        // With the 10 for the perfect Monday, 50 when the missed day closes.
        players.hasAura(player, 40);
        tickAll(player);
        liveUntil(MONDAY.plusDays(1));
        petrify(player, MONDAY.plusDays(2), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(4));

        assertThat(auraEvents(player, "MISSED_DAY")).containsExactly(-5);
        assertThat(streaks(player)).containsExactly(0, 0);
    }

    /** The goal's streak has two weeks in it; the third is spent in stone from its last day on, and not met. */
    @Test
    void aWeekWithStoneInItDoesNotEndAGoalsStreak() throws Exception {
        var player = players.register("FIGHTER");
        send(player, "/api/me/habits", """
                {"title": "Cello", "difficulty": "EASY", "goal": {"times": 1, "per": "WEEK"}}
                """).andExpect(status().isCreated());
        tick(player, "Cello").andExpect(status().isOk());
        liveUntil(MONDAY.plusDays(7));
        tick(player, "Cello").andExpect(status().isOk());
        liveUntil(MONDAY.plusDays(20));
        petrify(player, MONDAY.plusDays(20), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(21));
        assertThat(streak(player, "Cello")).isEqualTo(2);

        // The week after has no stone in it, and no cello either.
        liveUntil(MONDAY.plusDays(28));
        assertThat(streak(player, "Cello")).isZero();
    }

    @Test
    void aQuestlineWaitsForItsAnswerUntilAWeekAfterTheStone() throws Exception {
        var player = players.register("FIGHTER");
        long questline = questline(player, MONDAY.plusDays(2));
        petrify(player, MONDAY.plusDays(12), "Back.").andExpect(status().isCreated());

        liveUntil(MONDAY.plusDays(19));
        questlineDeadlines.failUnanswered();
        assertThat(questlineStatus(questline)).isEqualTo("OPEN");
        assertThat(auraEvents(player, "QUESTLINE_FAILED")).isEmpty();

        liveUntil(MONDAY.plusDays(20));
        questlineDeadlines.failUnanswered();
        assertThat(questlineStatus(questline)).isEqualTo("FAILED");
    }

    /** Woken by hand the player is awake, and that day is like any other: the days in stone end before it. */
    @Test
    void theDayThePlayerWakesThemselvesIsAnOrdinaryDay() throws Exception {
        var player = players.register("FIGHTER");
        // With the 10 for the perfect Monday, 50 when the missed day closes.
        players.hasAura(player, 40);
        tickAll(player);
        liveUntil(MONDAY.plusDays(1));
        petrify(player, MONDAY.plusDays(9), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(3));

        wake(player).andExpect(status().isOk()).andExpect(jsonPath("$.until").value(nullValue()));
        wake(player).andExpect(status().isConflict());
        assertThat(streaks(player)).containsExactly(1, 1);
        liveUntil(MONDAY.plusDays(4));
        assertThat(auraEvents(player, "MISSED_DAY")).containsExactly(-5);
        assertThat(streaks(player)).containsExactly(0, 0);
        // A week awake, counted from the day they woke.
        view(player).andExpect(jsonPath("$.availableFrom").value(MONDAY.plusDays(10).toString()));
    }

    @Test
    void whoDoesTheirHabitsOnTheDayTheyWakeKeepsTheirStreaks() throws Exception {
        var player = players.register("FIGHTER");
        tickAll(player);
        liveUntil(MONDAY.plusDays(1));
        petrify(player, MONDAY.plusDays(9), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(3));
        wake(player).andExpect(status().isOk());
        tickAll(player);

        liveUntil(MONDAY.plusDays(4));
        assertThat(auraEvents(player, "MISSED_DAY")).isEmpty();
        assertThat(auraEvents(player, "PERFECT_DAY")).containsExactly(10, 10);
        assertThat(streaks(player)).containsExactly(2, 2);
    }

    /** Woken on a Monday, the player has the whole week for the goal: no day of it was spent in stone. */
    @Test
    void aWeekThatOnlyBeginsWithWakingCountsForAGoal() throws Exception {
        var player = players.register("FIGHTER");
        send(player, "/api/me/habits", """
                {"title": "Cello", "difficulty": "EASY", "goal": {"times": 1, "per": "WEEK"}}
                """).andExpect(status().isCreated());
        tick(player, "Cello").andExpect(status().isOk());
        liveUntil(MONDAY.plusDays(6));
        petrify(player, MONDAY.plusDays(12), "Back.").andExpect(status().isCreated());
        liveUntil(MONDAY.plusDays(7));
        wake(player).andExpect(status().isOk());

        liveUntil(MONDAY.plusDays(14));
        assertThat(streak(player, "Cello")).isZero();
    }

    @Test
    void theNextTimeIsAfterAWeekAwake() throws Exception {
        var player = players.register("FIGHTER");
        view(player).andExpect(jsonPath("$.availableFrom").value(nullValue()));
        petrify(player, MONDAY.plusDays(1), "Back.").andExpect(status().isCreated());

        // Awake again from Wednesday, the 25th.
        liveUntil(MONDAY.plusDays(8));
        view(player).andExpect(jsonPath("$.availableFrom").value("2026-12-02"));
        petrify(player, MONDAY.plusDays(9), "Back.").andExpect(status().isConflict());

        liveUntil(MONDAY.plusDays(9));
        view(player).andExpect(jsonPath("$.availableFrom").value(nullValue()));
        petrify(player, MONDAY.plusDays(9), "Back.").andExpect(status().isCreated());
    }

    /** Woken on the day they went in, it was a mistake: as if it never happened, so the day counts too. */
    @Test
    void wakingOnTheSameDayTakesItBack() throws Exception {
        var player = players.register("FIGHTER");
        players.hasAura(player, 50);
        petrify(player, MONDAY.plusDays(4), "Back.").andExpect(status().isCreated());
        wake(player).andExpect(status().isOk())
                .andExpect(jsonPath("$.availableFrom").value(nullValue()))
                .andExpect(jsonPath("$.woken").value(nullValue()));
        petrify(player, MONDAY.plusDays(2), "Back.").andExpect(status().isCreated());
        wake(player).andExpect(status().isOk());

        liveUntil(MONDAY.plusDays(1));
        assertThat(auraEvents(player, "MISSED_DAY")).containsExactly(-5);
    }

    @Test
    void theReasonComesBackOnceOnWaking() throws Exception {
        var player = players.register("FIGHTER");
        petrify(player, MONDAY.plusDays(1), " The cello concert. ").andExpect(status().isCreated());
        view(player).andExpect(jsonPath("$.woken").value(nullValue()));

        liveUntil(MONDAY.plusDays(2));
        view(player).andExpect(jsonPath("$.woken").value("The cello concert."));
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.woken").value("The cello concert."));
        send(player, "/api/me/petrification/seen").andExpect(status().isNoContent());
        view(player).andExpect(jsonPath("$.woken").value(nullValue()));
    }

    @Test
    void theGuildSeesWhoIsStoneAndTheBossDoesNotCountThem() throws Exception {
        var player = players.register("FIGHTER");
        var guildmate = players.register("BARD");
        var third = players.register("SORCERER");
        long guild = players.newGuild(player, guildmate, third);
        petrify(player, MONDAY.plusDays(2), "A week in the mountains.").andExpect(status().isCreated());

        mvc.perform(get("/api/guilds/{id}/members", guild).session(guildmate.session()))
                .andExpect(jsonPath("$[*].petrifiedReason", contains("A week in the mountains.", null, null)));
        int perMember = jdbc.sql("""
                        SELECT b.hp_per_member FROM boss b JOIN raid r ON r.boss_code = b.code WHERE r.guild_id = :id
                        """)
                .param("id", raidOf(guildmate, guild)).query(Integer.class).single();
        assertThat(maxHp(guild)).isEqualTo(2 * perMember);
    }

    /** A guild of statues still has a boss with HP. */
    @Test
    void aGuildOfStatuesFacesABossForOne() throws Exception {
        var player = players.register("FIGHTER");
        long guild = players.newGuild(player);
        petrify(player, MONDAY.plusDays(2), "Back.").andExpect(status().isCreated());
        raidOf(player, guild);
        assertThat(maxHp(guild)).isPositive();
    }

    // ---- Helpers ----

    private static Instant noon(LocalDate day) {
        return day.atTime(12, 0).toInstant(ZoneOffset.UTC);
    }

    /** Every day up to {@code day} comes and the job closes the one before it, as it does at night. */
    private void liveUntil(LocalDate day) {
        for (LocalDate next = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).plusDays(1); !next.isAfter(day);
                next = next.plusDays(1)) {
            clock.set(noon(next));
            dailyReset.resetUsers();
        }
    }

    private ResultActions petrify(Player player, LocalDate until, String reason) throws Exception {
        return send(player, "/api/me/petrification", """
                {"until": "%s", "reason": "%s"}
                """.formatted(until, reason));
    }

    private ResultActions wake(Player player) throws Exception {
        return send(player, "/api/me/petrification/wake");
    }

    private ResultActions view(Player player) throws Exception {
        return mvc.perform(get("/api/me/petrification").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions send(Player player, String path) throws Exception {
        return mvc.perform(post(path).session(player.session()).with(csrf()));
    }

    private ResultActions send(Player player, String path, String body) throws Exception {
        return mvc.perform(post(path).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String habits(Player player) throws Exception {
        return mvc.perform(get("/api/habits").session(player.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** Ticks the first of today's habits that is still open. */
    private ResultActions tick(Player player) throws Exception {
        List<Integer> open = JsonPath.read(habits(player), "$[?(@.status == 'OPEN')].instanceId");
        return send(player, "/api/habits/%d/complete".formatted(open.getFirst()));
    }

    private ResultActions tick(Player player, String title) throws Exception {
        List<Integer> found = JsonPath.read(habits(player), "$[?(@.title == '%s')].instanceId".formatted(title));
        return send(player, "/api/habits/%d/complete".formatted(found.getFirst()));
    }

    private void tickAll(Player player) throws Exception {
        List<Integer> open = JsonPath.read(habits(player), "$[?(@.status == 'OPEN')].instanceId");
        for (int id : open) {
            send(player, "/api/habits/%d/complete".formatted(id)).andExpect(status().isOk());
        }
    }

    private List<Integer> streaks(Player player) throws Exception {
        return JsonPath.read(habits(player), "$[*].streak");
    }

    private int streak(Player player, String title) throws Exception {
        List<Integer> found = JsonPath.read(habits(player), "$[?(@.title == '%s')].streak".formatted(title));
        return found.getFirst();
    }

    /** An open questline with one done quest in it, so that it could be finished. */
    private long questline(Player player, LocalDate deadline) throws Exception {
        String created = send(player, "/api/me/questlines", """
                {"title": "Paint the fence", "deadline": "%s"}
                """.formatted(deadline)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();
        String quest = send(player, "/api/me/quests", """
                {"title": "Buy paint", "difficulty": "EASY", "questlineId": %d}
                """.formatted(id)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        players.completeQuest(player, ((Number) JsonPath.read(quest, "$.id")).longValue()).andExpect(status().isOk());
        return id;
    }

    private String questlineStatus(long id) {
        return jdbc.sql("SELECT status FROM questline WHERE id = :id").param("id", id).query(String.class).single();
    }

    private List<Integer> auraEvents(Player player, String source) {
        return jdbc.sql("SELECT amount FROM xp_event WHERE user_id = :id AND source = :source ORDER BY id")
                .param("id", player.id()).param("source", source).query(Integer.class).list();
    }

    /** Asks for the raid, which creates it, and gives the guild's id back. */
    private long raidOf(Player player, long guild) throws Exception {
        mvc.perform(get("/api/guilds/{id}/raid", guild).session(player.session())).andExpect(status().isOk());
        return guild;
    }

    private int maxHp(long guild) {
        return jdbc.sql("SELECT max_hp FROM raid WHERE guild_id = :id").param("id", guild).query(Integer.class).single();
    }
}
