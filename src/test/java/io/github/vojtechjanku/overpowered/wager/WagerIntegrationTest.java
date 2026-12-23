package io.github.vojtechjanku.overpowered.wager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;

import io.github.vojtechjanku.overpowered.MutableClock;
import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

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
 * A wager: a player's own quest with gold staked on it, open to the whole guild for a week. The
 * first guildmate to finish it takes the stake on top of what the quest pays, and an Aura. The
 * clock is the test's. Scheduling is off, so the test runs the job itself; the annotations match
 * {@code DailyResetIntegrationTest}'s, so they share one Spring context.
 */
@SpringBootTest(properties = "overpowered.scheduling.enabled=false")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, MutableClock.Config.class})
class WagerIntegrationTest {

    private static final Instant NOON = Instant.parse("2026-11-24T12:00:00Z");
    private static final Duration A_WEEK = Duration.ofDays(7);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    WagerDeadlineJob job;

    TestPlayers players;
    Player alice;
    Player bob;

    /** Alice has 40 gold and a guild with Bob. */
    @BeforeEach
    void setUp() throws Exception {
        clock.set(NOON);
        players = new TestPlayers(mvc, jdbc);
        alice = players.register("FIGHTER");
        bob = players.register("FIGHTER");
        players.doQuest(alice, "HARD", "[\"STR\"]");
        players.doQuest(alice, "HARD", "[\"STR\"]");
        players.newGuild(alice, bob);
    }

    // --- Placing one --------------------------------------------------------------------------

    @Test
    void aQuestBecomesAWagerForTheWholeGuild() throws Exception {
        long questId = players.newQuest(alice, "Swim a kilometre", "HARD", "[\"STR\", \"TEN\"]");

        place(alice, questId).andExpect(status().isCreated());

        // Paid at once, and off her own list.
        assertThat(players.gold(alice)).isZero();
        assertThat(openQuests(alice)).isEmpty();
        wagers(bob)
                .andExpect(jsonPath("$.wagers", hasSize(1)))
                .andExpect(jsonPath("$.wagers[0].title").value("Swim a kilometre"))
                .andExpect(jsonPath("$.wagers[0].difficulty").value("HARD"))
                .andExpect(jsonPath("$.wagers[0].stats", contains("STR", "TEN")))
                .andExpect(jsonPath("$.wagers[0].by").value(nameOf(alice)))
                .andExpect(jsonPath("$.wagers[0].stake").value(40))
                .andExpect(jsonPath("$.wagers[0].status").value("OPEN"))
                .andExpect(jsonPath("$.wagers[0].daysLeft").value(7))
                .andExpect(jsonPath("$.wagers[0].mine").value(false));
        wagers(alice).andExpect(jsonPath("$.wagers[0].mine").value(true));
    }

    @Test
    void aWageredQuestIsNoLongerTheirsToTouch() throws Exception {
        long questId = players.newQuest(alice, "Given away", "EASY", "[\"STR\"]");
        place(alice, questId).andExpect(status().isCreated());

        players.completeQuest(alice, questId).andExpect(status().isConflict());
        place(alice, questId).andExpect(status().isConflict());
        mvc.perform(delete("/api/me/quests/{id}", questId).session(alice.session()).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(patch("/api/me/quests/{id}", questId).session(alice.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());

        assertThat(players.gold(alice)).isEqualTo(30);
    }

    /** Nothing to choose: twice the gold the quest pays, so a harder quest is a bigger prize. */
    @Test
    void theStakeFollowsTheDifficulty() throws Exception {
        wagers(alice)
                .andExpect(jsonPath("$.stakes.EASY").value(10))
                .andExpect(jsonPath("$.stakes.MEDIUM").value(20))
                .andExpect(jsonPath("$.stakes.HARD").value(40));

        place(alice, players.newQuest(alice, "Easy", "EASY", "[\"STR\"]"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stake").value(10));
        place(alice, players.newQuest(alice, "Medium", "MEDIUM", "[\"STR\"]"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stake").value(20));

        assertThat(players.gold(alice)).isEqualTo(40 - 10 - 20);
    }

    @Test
    void withoutTheGoldForItTheQuestStays() throws Exception {
        newWager(alice, "First", "EASY");
        long questId = players.newQuest(alice, "Too dear", "HARD", "[\"STR\"]");

        place(alice, questId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Not enough gold"));

        assertThat(players.gold(alice)).isEqualTo(30);
        assertThat(openQuests(alice)).containsExactly("Too dear");
    }

    @Test
    void aWagerNeedsAGuildmateAndAnOpenQuestOfTheirOwn() throws Exception {
        long bobsQuest = players.newQuest(bob, "Bob's", "EASY", "[\"STR\"]");
        long done = players.newQuest(alice, "Done", "EASY", "[\"STR\"]");
        players.completeQuest(alice, done);
        place(alice, bobsQuest).andExpect(status().isNotFound());
        place(alice, done).andExpect(status().isConflict());

        long questId = players.newQuest(alice, "Alone", "EASY", "[\"STR\"]");
        wagers(alice).andExpect(jsonPath("$.canPlace").value(true));
        leaveGuild(bob);
        wagers(alice).andExpect(jsonPath("$.canPlace").value(false));
        place(alice, questId).andExpect(status().isConflict());
        leaveGuild(alice);
        wagers(alice).andExpect(status().isOk()).andExpect(jsonPath("$.canPlace").value(false));
        place(alice, questId).andExpect(status().isConflict());

        assertThat(openQuests(alice)).containsExactly("Alone");
    }

    @Test
    void atMostThreeAreOpenAtOnce() throws Exception {
        for (int i = 0; i < 3; i++) {
            newWager(alice, "Wager " + i, "EASY");
        }
        long fourth = players.newQuest(alice, "One too many", "EASY", "[\"STR\"]");

        place(alice, fourth).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("At most 3")));

        assertThat(players.gold(alice)).isEqualTo(10);
    }

    @Test
    void aQuestInAQuestlineLeavesItForTheWager() throws Exception {
        var created = mvc.perform(post("/api/me/questlines").session(alice.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "The goal", "deadline": "2026-12-01"}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long questlineId = ((Number) JsonPath.read(created, "$.id")).longValue();
        long questId = players.newQuest(alice, "A step", "EASY", "[\"STR\"]");
        mvc.perform(patch("/api/me/quests/{id}", questId).session(alice.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questlineId\": %d}".formatted(questlineId)))
                .andExpect(status().isOk());

        place(alice, questId).andExpect(status().isCreated());

        mvc.perform(get("/api/me/questlines").session(alice.session()))
                .andExpect(jsonPath("$[0].quests", empty()));
    }

    // --- Winning one --------------------------------------------------------------------------

    @Test
    void theFirstToFinishTakesTheStakeTheQuestsPayAndAnAura() throws Exception {
        long wagerId = newWager(alice, "Swim a kilometre", "HARD");

        // HARD pays 50 XP and 20 gold; the stake comes on top.
        finish(bob, wagerId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.xp[0].amount").value(50))
                .andExpect(jsonPath("$.reward.gold").value(20 + 40))
                .andExpect(jsonPath("$.reward.aura").value(6))
                .andExpect(jsonPath("$.reward.damage").value(50))
                .andExpect(jsonPath("$.wager.status").value("WON"));

        assertThat(players.gold(bob)).isEqualTo(60);
        assertThat(players.totalXp(bob, "AURA")).isEqualTo(6);
        assertThat(players.gold(alice)).isZero();
        // Everyone sees who won, Alice too, and the boss's hits name Bob and what he did.
        wagers(alice)
                .andExpect(jsonPath("$.wagers[0].status").value("WON"))
                .andExpect(jsonPath("$.wagers[0].winner").value(nameOf(bob)));
        mvc.perform(get("/api/me/raid").session(alice.session()))
                .andExpect(jsonPath("$.hits[-1].displayName").value(nameOf(bob)))
                .andExpect(jsonPath("$.hits[-1].title").value("Swim a kilometre"));
        // It is Bob's deed: not back on Alice's list, not among what she did today.
        mvc.perform(get("/api/me/quests").session(alice.session()))
                .andExpect(jsonPath("$[?(@.title == 'Swim a kilometre')]", empty()));
    }

    @Test
    void aHarderWagerPaysMoreAura() throws Exception {
        wagers(bob)
                .andExpect(jsonPath("$.winnerAura.EASY").value(2))
                .andExpect(jsonPath("$.winnerAura.MEDIUM").value(4))
                .andExpect(jsonPath("$.winnerAura.HARD").value(6));

        finish(bob, newWager(alice, "Easy", "EASY")).andExpect(jsonPath("$.reward.aura").value(2));
        finish(bob, newWager(alice, "Medium", "MEDIUM")).andExpect(jsonPath("$.reward.aura").value(4));

        assertThat(players.totalXp(bob, "AURA")).isEqualTo(2 + 4);
    }

    @Test
    void aRepeatFromTheWinnerGetsTheSameAnswerAndPaysOnce() throws Exception {
        long wagerId = newWager(alice, "Twice", "HARD");

        String first = finish(bob, wagerId).andReturn().getResponse().getContentAsString();
        finish(bob, wagerId).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo(first));

        assertThat(players.gold(bob)).isEqualTo(60);
        assertThat(players.totalXp(bob, "AURA")).isEqualTo(6);
    }

    @Test
    void theOneWhoStakedCannotWinItAndAStrangerCannotSeeIt() throws Exception {
        long wagerId = newWager(alice, "Not for me", "EASY");
        var stranger = players.register("FIGHTER");
        players.newGuild(stranger);

        finish(alice, wagerId).andExpect(status().isConflict());
        finish(stranger, wagerId).andExpect(status().isNotFound());
        wagers(stranger).andExpect(jsonPath("$.wagers", empty()));

        assertThat(players.gold(alice)).isEqualTo(30);
    }

    @Test
    void onlyOneOfManyAtOnceWins() throws Exception {
        List<Player> racers = new ArrayList<>(List.of(bob));
        String code = jdbc.sql("""
                SELECT g.invite_code FROM guild g JOIN guild_member m ON m.guild_id = g.id WHERE m.user_id = :id
                """).param("id", alice.id()).query(String.class).single();
        for (int i = 0; i < 5; i++) {
            var racer = players.register("FIGHTER");
            mvc.perform(post("/api/guilds/join").session(racer.session()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"inviteCode\": \"%s\"}".formatted(code)))
                    .andExpect(status().isOk());
            racers.add(racer);
        }
        long wagerId = newWager(alice, "The race", "HARD");

        List<Integer> answers = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(racers.size())) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (Player racer : racers) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return finish(racer, wagerId).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (var future : futures) {
                answers.add(future.get());
            }
        }

        assertThat(answers).containsExactlyInAnyOrder(200, 409, 409, 409, 409, 409);
        long goldOfAll = racers.stream().mapToLong(players::gold).sum();
        assertThat(goldOfAll).isEqualTo(60);
        assertThat(racers.stream().mapToLong(racer -> players.totalXp(racer, "STR")).sum()).isEqualTo(50);
    }

    @Test
    void theAuraIsPaidForThreeWinsADay() throws Exception {
        for (int i = 0; i < 4; i++) {
            finish(bob, newWager(alice, "Wager " + i, "EASY"))
                    .andExpect(jsonPath("$.reward.aura").value(i < 3 ? 2 : 0))
                    .andExpect(jsonPath("$.reward.gold").value(5 + 10));
        }
        assertThat(players.totalXp(bob, "AURA")).isEqualTo(3 * 2);
    }

    // --- Nobody took it -----------------------------------------------------------------------

    @Test
    void unwonAfterAWeekHalfTheStakeAndTheQuestComeBack() throws Exception {
        long wagerId = newWager(alice, "Too hard", "HARD");

        clock.set(NOON.plus(A_WEEK).minusSeconds(1));
        job.closeOverdue();
        assertThat(players.gold(alice)).isZero();
        wagers(bob).andExpect(jsonPath("$.wagers[0].daysLeft").value(1));

        // Over at the minute, whether the job has run or not.
        clock.set(NOON.plus(A_WEEK));
        finish(bob, wagerId).andExpect(status().isConflict());
        job.closeOverdue();
        job.closeOverdue();

        // Half of 40, once.
        assertThat(players.gold(alice)).isEqualTo(20);
        assertThat(players.gold(bob)).isZero();
        assertThat(openQuests(alice)).containsExactly("Too hard");
        wagers(alice).andExpect(jsonPath("$.wagers[0].status").value("LAPSED"));
        finish(bob, wagerId).andExpect(status().isConflict());
    }

    @Test
    void theQuestThatCameBackIsAnOrdinaryOneAgain() throws Exception {
        long questId = players.newQuest(alice, "Second try", "MEDIUM", "[\"STR\"]");
        place(alice, questId).andExpect(status().isCreated());
        clock.set(NOON.plus(A_WEEK));
        job.closeOverdue();

        place(alice, questId).andExpect(status().isCreated());
        clock.set(NOON.plus(A_WEEK).plus(A_WEEK));
        job.closeOverdue();
        players.completeQuest(alice, questId).andExpect(status().isOk())
                .andExpect(jsonPath("$.reward.gold").value(10));
    }

    @Test
    void theQuestThatCameBackCanBeDeleted() throws Exception {
        long questId = players.newQuest(alice, "Never mind", "EASY", "[\"STR\"]");
        place(alice, questId).andExpect(status().isCreated());
        clock.set(NOON.plus(A_WEEK));
        job.closeOverdue();

        mvc.perform(delete("/api/me/quests/{id}", questId).session(alice.session()).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(openQuests(alice)).isEmpty();
        // The gold's record stays: 10 out, 5 back.
        assertThat(players.gold(alice)).isEqualTo(35);
        wagers(alice).andExpect(jsonPath("$.wagers", empty()));
    }

    @Test
    void aStakeStaysOnTheTableWhenItsOwnerLeavesTheGuild() throws Exception {
        long wagerId = newWager(alice, "Left behind", "HARD");
        leaveGuild(alice);

        finish(bob, wagerId).andExpect(status().isOk()).andExpect(jsonPath("$.reward.gold").value(60));
    }

    @Test
    void aClosedOneIsShownForADay() throws Exception {
        finish(bob, newWager(alice, "Yesterday's news", "EASY")).andExpect(status().isOk());

        clock.set(NOON.plus(Duration.ofHours(23)));
        wagers(alice).andExpect(jsonPath("$.wagers", hasSize(1)));
        clock.set(NOON.plus(Duration.ofHours(25)));
        wagers(alice).andExpect(jsonPath("$.wagers", empty()));
    }

    // --- The quiet mark that there is something new --------------------------------------------

    @Test
    void somethingNewIsMarkedUntilThePlayerLooks() throws Exception {
        long wagerId = newWager(alice, "Fresh", "EASY");
        // New to Bob, not to Alice, who made it.
        wagers(bob).andExpect(jsonPath("$.wagers[0].fresh").value(true));
        wagers(alice).andExpect(jsonPath("$.wagers[0].fresh").value(false));
        // Every page's navigation says so too, from the status.
        assertThat(newsFor(bob)).isTrue();
        assertThat(newsFor(alice)).isFalse();

        clock.set(NOON.plusSeconds(60));
        mvc.perform(post("/api/me/wagers/seen").session(bob.session()).with(csrf())).andExpect(status().isNoContent());
        wagers(bob).andExpect(jsonPath("$.wagers[0].fresh").value(false));
        assertThat(newsFor(bob)).isFalse();

        // Won: news to Alice, not to Bob, who won it.
        clock.set(NOON.plusSeconds(120));
        finish(bob, wagerId).andExpect(status().isOk());
        wagers(alice).andExpect(jsonPath("$.wagers[0].fresh").value(true));
        wagers(bob).andExpect(jsonPath("$.wagers[0].fresh").value(false));
        assertThat(newsFor(alice)).isTrue();
        assertThat(newsFor(bob)).isFalse();
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions place(Player player, long questId) throws Exception {
        return mvc.perform(post("/api/me/quests/{id}/wager", questId).session(player.session()).with(csrf()));
    }

    /** A Strength quest of the player's, turned into a wager. EASY stakes 10 gold, HARD 40. */
    private long newWager(Player player, String title, String difficulty) throws Exception {
        var created = place(player, players.newQuest(player, title, difficulty, "[\"STR\"]"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }

    private ResultActions finish(Player player, long wagerId) throws Exception {
        return mvc.perform(post("/api/wagers/{id}/complete", wagerId).session(player.session()).with(csrf()));
    }

    private ResultActions wagers(Player player) throws Exception {
        return mvc.perform(get("/api/me/wagers").session(player.session())).andExpect(status().isOk());
    }

    private boolean newsFor(Player player) throws Exception {
        return JsonPath.read(mvc.perform(get("/api/me/status").session(player.session()))
                .andReturn().getResponse().getContentAsString(), "$.wagerNews");
    }

    private void leaveGuild(Player player) throws Exception {
        mvc.perform(post("/api/guilds/leave").session(player.session()).with(csrf())).andExpect(status().isNoContent());
    }

    private List<String> openQuests(Player player) throws Exception {
        String quests = mvc.perform(get("/api/me/quests").session(player.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(quests, "$[?(@.status == 'OPEN')].title");
    }

    private String nameOf(Player player) {
        return jdbc.sql("SELECT display_name FROM app_user WHERE id = :id")
                .param("id", player.id()).query(String.class).single();
    }
}
