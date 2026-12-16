package io.github.vojtechjanku.overpowered.quest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Questlines against a real Postgres: a goal with a deadline that groups quests. Quests are
 * created under it or moved in and out; deleting it hands its quests back to the loose list.
 * Deadlines are set relative to the real clock in the test players' zone (Prague), and moved
 * into the past by SQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class QuestlineIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;

    @BeforeEach
    void setUp() {
        players = new TestPlayers(mvc, jdbc);
    }

    // --- Creating -----------------------------------------------------------------------------

    @Test
    void aQuestlineIsCreatedOpenAndHoldsTheQuestsCreatedUnderIt() throws Exception {
        var player = players.register("FIGHTER");

        var created = createQuestline(player, """
                {"title": "  Run a half marathon  ", "deadline": "%s"}
                """.formatted(inDays(7)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Run a half marathon"))
                .andExpect(jsonPath("$.deadline").value(inDays(7).toString()))
                .andExpect(jsonPath("$.daysLeft").value(7))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closedAt").doesNotExist())
                .andExpect(jsonPath("$.quests", empty()))
                .andReturn().getResponse().getContentAsString();
        long questlineId = ((Number) JsonPath.read(created, "$.id")).longValue();

        createQuest(player, """
                {"title": "Buy running shoes", "difficulty": "EASY", "questlineId": %d}
                """.formatted(questlineId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questlineId").value(questlineId));

        questlines(player)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(questlineId))
                .andExpect(jsonPath("$[0].quests[*].title", contains("Buy running shoes")));
        looseQuests(player).andExpect(jsonPath("$[*].title", not(hasItem("Buy running shoes"))));
    }

    @Test
    void invalidQuestlinesAreBadRequests() throws Exception {
        var player = players.register("BARD");

        createQuestline(player, """
                {"title": " ", "deadline": "%s"}
                """.formatted(inDays(7))).andExpect(status().isBadRequest());
        createQuestline(player, """
                {"title": "%s", "deadline": "%s"}
                """.formatted("x".repeat(65), inDays(7))).andExpect(status().isBadRequest());
        createQuestline(player, """
                {"title": "No deadline"}
                """).andExpect(status().isBadRequest());
        createQuestline(player, """
                {"title": "Yesterday", "deadline": "%s"}
                """.formatted(inDays(-1))).andExpect(status().isBadRequest());
        createQuestline(player, """
                {"title": "Too far", "deadline": "%s"}
                """.formatted(inDays(366))).andExpect(status().isBadRequest());
        questlines(player).andExpect(jsonPath("$", empty()));

        // The edges: today, and a year ahead.
        createQuestline(player, """
                {"title": "Today", "deadline": "%s"}
                """.formatted(inDays(0))).andExpect(status().isCreated());
        createQuestline(player, """
                {"title": "A year", "deadline": "%s"}
                """.formatted(inDays(365))).andExpect(status().isCreated());
        questlines(player).andExpect(jsonPath("$[*].title", contains("Today", "A year")));
    }

    @Test
    void theTimerCountsTheDaysLeft() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Learn a song");

        deadlineIn(questlineId, 0);
        questlines(player).andExpect(jsonPath("$[0].daysLeft").value(0));
        deadlineIn(questlineId, -1);
        questlines(player).andExpect(jsonPath("$[0].daysLeft").value(-1));
    }

    @Test
    void atMostFiveQuestlinesCanBeOpen() throws Exception {
        var player = players.register("BARD");
        for (int i = 1; i <= 5; i++) {
            newQuestline(player, "Goal " + i);
        }

        createQuestline(player, """
                {"title": "One too many", "deadline": "%s"}
                """.formatted(inDays(7))).andExpect(status().isBadRequest());
    }

    // --- Moving -------------------------------------------------------------------------------

    @Test
    void anOpenQuestMovesIntoAQuestlineAndBackOut() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Record an album");
        long questId = players.newQuest(player, "Write ten songs", "HARD", "[]");

        move(player, questId, String.valueOf(questlineId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questlineId").value(questlineId));
        questlines(player).andExpect(jsonPath("$[0].quests[*].title", contains("Write ten songs")));
        looseQuests(player).andExpect(jsonPath("$", empty()));

        move(player, questId, "null")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questlineId").doesNotExist());
        questlines(player).andExpect(jsonPath("$[0].quests", empty()));
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Write ten songs")));
    }

    @Test
    void aDoneQuestStaysWhereItIs() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Record an album");
        long questId = players.newQuest(player, "Buy a microphone", "EASY", "[]");
        players.completeQuest(player, questId).andExpect(status().isOk());

        move(player, questId, String.valueOf(questlineId)).andExpect(status().isConflict());
        questlines(player).andExpect(jsonPath("$[0].quests", empty()));
    }

    // --- The order ----------------------------------------------------------------------------

    @Test
    void aQuestIsPutBeforeAnotherOnTheLooseList() throws Exception {
        var player = players.register("BARD");
        long first = players.newQuest(player, "First", "EASY", "[]");
        long second = players.newQuest(player, "Second", "EASY", "[]");
        long third = players.newQuest(player, "Third", "EASY", "[]");
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("First", "Second", "Third")));

        moveBefore(player, third, "null", first).andExpect(status().isOk());
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Third", "First", "Second")));

        // Before nothing: last.
        move(player, third, "null").andExpect(status().isOk());
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("First", "Second", "Third")));

        // A new quest still goes last, whatever was moved before it.
        moveBefore(player, second, "null", first).andExpect(status().isOk());
        players.newQuest(player, "Fourth", "EASY", "[]");
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Second", "First", "Third", "Fourth")));
    }

    @Test
    void aQuestMovesIntoAQuestlineAtAChosenPlaceAndTheOrderStays() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Record an album");
        long write = questIn(player, "Write ten songs", questlineId);
        long record = questIn(player, "Record them", questlineId);
        long loose = players.newQuest(player, "Rent a studio", "EASY", "[]");

        moveBefore(player, loose, String.valueOf(questlineId), record)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questlineId").value(questlineId));
        questlines(player).andExpect(jsonPath("$[0].quests[*].title",
                contains("Write ten songs", "Rent a studio", "Record them")));

        // A done quest keeps its place in the stack, and the others can be put around it.
        players.completeQuest(player, loose).andExpect(status().isOk());
        moveBefore(player, record, String.valueOf(questlineId), write).andExpect(status().isOk());
        questlines(player).andExpect(jsonPath("$[0].quests[*].title",
                contains("Record them", "Write ten songs", "Rent a studio")));

        // Back out, to the top of the loose list.
        long other = players.newQuest(player, "Buy strings", "EASY", "[]");
        moveBefore(player, write, "null", other).andExpect(status().isOk());
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Write ten songs", "Buy strings")));
    }

    @Test
    void aQuestPutBeforeOneThatIsNotInThatListGoesLast() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Record an album");
        long inside = questIn(player, "Write ten songs", questlineId);
        long first = players.newQuest(player, "First", "EASY", "[]");
        players.newQuest(player, "Second", "EASY", "[]");

        moveBefore(player, first, "null", inside).andExpect(status().isOk());
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Second", "First")));
    }

    // --- The stack ----------------------------------------------------------------------------

    @Test
    void aQuestlineStackShowsDoneQuestsCrossedOffNotRemoved() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Learn the guitar");
        long first = questIn(player, "Buy a guitar", questlineId);
        questIn(player, "Learn three chords", questlineId);
        players.completeQuest(player, first).andExpect(status().isOk());
        // Done yesterday: the loose list would have dropped it, the stack keeps it.
        jdbc.sql("UPDATE quest SET completed_at = completed_at - interval '1 day' WHERE id = :id")
                .param("id", first).update();

        questlines(player)
                .andExpect(jsonPath("$[0].quests[*].title", contains("Buy a guitar", "Learn three chords")))
                .andExpect(jsonPath("$[0].quests[0].status").value("DONE"))
                .andExpect(jsonPath("$[0].quests[1].status").value("OPEN"));
    }

    // --- Finishing ----------------------------------------------------------------------------

    @Test
    void aQuestlineFinishesOnlyWithADoneQuestAndNoOpenOne() throws Exception {
        var player = players.register("FIGHTER");
        long questlineId = newQuestline(player, "Run a half marathon");

        finish(player, questlineId).andExpect(status().isConflict());
        long step = questIn(player, "Run 10 km", questlineId);
        finish(player, questlineId).andExpect(status().isConflict());

        players.completeQuest(player, step).andExpect(status().isOk());
        finish(player, questlineId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questline.id").value(questlineId))
                .andExpect(jsonPath("$.questline.status").value("FINISHED"))
                .andExpect(jsonPath("$.questline.closedAt").isNotEmpty())
                .andExpect(jsonPath("$.questline.quests[*].title", contains("Run 10 km")));

        finish(player, questlineId).andExpect(status().isConflict());
    }

    @Test
    void everyQuestlineFinishedAfterItsFirstDayPaysAura() throws Exception {
        var player = players.register("BARD");
        long first = doneQuestline(player, "Learn a song");
        long second = doneQuestline(player, "Fix the bike");
        startedDaysAgo(first, 1);
        startedDaysAgo(second, 1);
        long auraBefore = players.totalXp(player, "AURA");

        finish(player, first).andExpect(jsonPath("$.reward.aura").value(10));
        finish(player, second).andExpect(jsonPath("$.reward.aura").value(10));

        assertThat(players.totalXp(player, "AURA")).isEqualTo(auraBefore + 20);
        assertThat(jdbc.sql("""
                        SELECT questline_id FROM xp_event
                        WHERE user_id = :userId AND source = 'QUESTLINE' ORDER BY questline_id
                        """)
                .param("userId", player.id())
                .query(Long.class)
                .list()).containsExactly(first, second);
    }

    @Test
    void aFinishedQuestlineLeavesThePanelWithItsQuests() throws Exception {
        var player = players.register("BARD");
        long questlineId = doneQuestline(player, "Learn a song");

        finish(player, questlineId).andExpect(status().isOk());

        questlines(player).andExpect(jsonPath("$", empty()));
        looseQuests(player).andExpect(jsonPath("$", empty()));
    }

    @Test
    void aFinishedQuestlineTakesNoNewQuestsAndStays() throws Exception {
        var player = players.register("BARD");
        long questlineId = doneQuestline(player, "Learn a song");
        finish(player, questlineId).andExpect(status().isOk());
        long loose = players.newQuest(player, "Tune the guitar", "EASY", "[]");

        createQuest(player, """
                {"title": "One more", "difficulty": "EASY", "questlineId": %d}
                """.formatted(questlineId)).andExpect(status().isConflict());
        move(player, loose, String.valueOf(questlineId)).andExpect(status().isConflict());
        mvc.perform(delete("/api/me/questlines/{id}", questlineId).session(player.session()).with(csrf()))
                .andExpect(status().isConflict());
    }

    @Test
    void anotherPlayersQuestlineCannotBeFinished() throws Exception {
        long questlineId = doneQuestline(players.register("BARD"), "Mine");

        finish(players.register("BARD"), questlineId).andExpect(status().isNotFound());
    }

    // --- After the deadline: the answer -------------------------------------------------------

    @Test
    void iDidntFailsItCostsAuraAndReturnsItsOpenQuests() throws Exception {
        var player = players.register("FIGHTER");
        long questlineId = newQuestline(player, "Run a half marathon");
        long done = questIn(player, "Run 10 km", questlineId);
        questIn(player, "Run 15 km", questlineId);
        players.completeQuest(player, done).andExpect(status().isOk());
        deadlineIn(questlineId, -1);
        long auraBefore = players.totalXp(player, "AURA");

        fail(player, questlineId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questline.status").value("FAILED"))
                .andExpect(jsonPath("$.questline.closedAt").isNotEmpty())
                .andExpect(jsonPath("$.questline.quests[*].title", contains("Run 10 km")))
                .andExpect(jsonPath("$.reward.aura").value(-10));

        assertThat(players.totalXp(player, "AURA")).isEqualTo(auraBefore - 10);
        assertThat(jdbc.sql("SELECT source FROM xp_event WHERE questline_id = :id")
                .param("id", questlineId).query(String.class).single()).isEqualTo("QUESTLINE_FAILED");
        questlines(player).andExpect(jsonPath("$", empty()));
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Run 15 km")));
    }

    /** No Aura on demand: a goal of one quest, started and finished at once, pays nothing. */
    @Test
    void aQuestlineStartedTodayFinishesButPaysNothing() throws Exception {
        var player = players.register("BARD");
        long questlineId = doneQuestline(player, "Learn a song");
        long auraBefore = players.totalXp(player, "AURA");

        finish(player, questlineId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questline.status").value("FINISHED"))
                .andExpect(jsonPath("$.reward.aura").value(0));

        assertThat(players.totalXp(player, "AURA")).isEqualTo(auraBefore);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM xp_event WHERE questline_id = :id")
                .param("id", questlineId).query(Long.class).single()).isZero();
    }

    @Test
    void iMadeItAfterTheDeadlinePays() throws Exception {
        var player = players.register("BARD");
        long questlineId = doneQuestline(player, "Learn a song");
        startedDaysAgo(questlineId, 8);
        deadlineIn(questlineId, -1);

        finish(player, questlineId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questline.status").value("FINISHED"))
                .andExpect(jsonPath("$.reward.aura").value(10));
    }

    @Test
    void aQuestlineIsAnsweredOnce() throws Exception {
        var player = players.register("BARD");
        long questlineId = doneQuestline(player, "Learn a song");
        deadlineIn(questlineId, -1);
        long auraBefore = players.totalXp(player, "AURA");

        fail(player, questlineId).andExpect(status().isOk());
        fail(player, questlineId).andExpect(status().isConflict());
        finish(player, questlineId).andExpect(status().isConflict());

        assertThat(players.totalXp(player, "AURA")).isEqualTo(auraBefore - 10);
    }

    @Test
    void failingNeedsThePassedDeadline() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Learn a song");
        deadlineIn(questlineId, 0);

        fail(player, questlineId).andExpect(status().isConflict());
        questlines(player).andExpect(jsonPath("$[0].status").value("OPEN"));

        deadlineIn(questlineId, -1);
        fail(players.register("BARD"), questlineId).andExpect(status().isNotFound());
        questlines(player).andExpect(jsonPath("$[0].status").value("OPEN"));
    }

    // --- Deleting -----------------------------------------------------------------------------

    @Test
    void anOverdueQuestlineCannotBeDropped() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Learn a song");
        deadlineIn(questlineId, -1);

        mvc.perform(delete("/api/me/questlines/{id}", questlineId).session(player.session()).with(csrf()))
                .andExpect(status().isConflict());
        questlines(player).andExpect(jsonPath("$[*].title", contains("Learn a song")));
    }

    @Test
    void deletingAnOpenQuestlineSendsItsQuestsBackToTheLooseList() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "Write a novel");
        questIn(player, "Outline the plot", questlineId);
        long done = questIn(player, "Name the hero", questlineId);
        players.completeQuest(player, done).andExpect(status().isOk());
        long xpBefore = allXp(player);

        mvc.perform(delete("/api/me/questlines/{id}", questlineId).session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());

        questlines(player).andExpect(jsonPath("$", empty()));
        looseQuests(player).andExpect(jsonPath("$[*].title", contains("Outline the plot", "Name the hero")));
        assertThat(allXp(player)).isEqualTo(xpBefore);
        mvc.perform(delete("/api/me/questlines/{id}", questlineId).session(player.session()).with(csrf()))
                .andExpect(status().isNotFound());
    }

    // --- Someone else's -----------------------------------------------------------------------

    @Test
    void anotherPlayersQuestlineIsNotFound() throws Exception {
        var owner = players.register("BARD");
        long questlineId = newQuestline(owner, "Mine");
        var someoneElse = players.register("BARD");
        long theirQuest = players.newQuest(someoneElse, "Theirs", "EASY", "[]");

        createQuest(someoneElse, """
                {"title": "Sneak in", "difficulty": "EASY", "questlineId": %d}
                """.formatted(questlineId)).andExpect(status().isNotFound());
        move(someoneElse, theirQuest, String.valueOf(questlineId)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/me/questlines/{id}", questlineId).session(someoneElse.session()).with(csrf()))
                .andExpect(status().isNotFound());

        questlines(owner).andExpect(jsonPath("$[0].quests", empty()));
        questlines(someoneElse).andExpect(jsonPath("$", empty()));
    }

    // --- Limits and login ---------------------------------------------------------------------

    @Test
    void questsInAQuestlineCountTowardTheOpenQuestLimit() throws Exception {
        var player = players.register("BARD");
        long questlineId = newQuestline(player, "A big one");
        for (int i = 1; i <= 30; i++) {
            questIn(player, "Step " + i, questlineId);
        }

        createQuest(player, """
                {"title": "One too many", "difficulty": "EASY"}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void questlinesNeedALogin() throws Exception {
        mvc.perform(get("/api/me/questlines")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/questlines").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Sneak"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions createQuestline(Player player, String json) throws Exception {
        return mvc.perform(post("/api/me/questlines").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private long newQuestline(Player player, String title) throws Exception {
        var created = createQuestline(player, """
                {"title": "%s", "deadline": "%s"}
                """.formatted(title, inDays(7)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }

    /** A day counted from today in Prague, the zone {@link TestPlayers#register(String)} gives a player. */
    private static LocalDate inDays(int days) {
        return LocalDate.now(ZoneId.of("Europe/Prague")).plusDays(days);
    }

    /** Moves a deadline to {@code days} from today: negative is in the past. */
    private void deadlineIn(long questlineId, int days) {
        jdbc.sql("UPDATE questline SET deadline = :deadline WHERE id = :id")
                .param("deadline", inDays(days))
                .param("id", questlineId)
                .update();
    }

    /** Moves the start back by whole days, so the questline began on an earlier day. */
    private void startedDaysAgo(long questlineId, int days) {
        jdbc.sql("UPDATE questline SET created_at = created_at - make_interval(days => :days) WHERE id = :id")
                .param("days", days)
                .param("id", questlineId)
                .update();
    }

    private ResultActions createQuest(Player player, String json) throws Exception {
        return mvc.perform(post("/api/me/quests").session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private long questIn(Player player, String title, long questlineId) throws Exception {
        var created = createQuest(player, """
                {"title": "%s", "difficulty": "EASY", "questlineId": %d}
                """.formatted(title, questlineId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }

    /** {@code questlineId} is JSON: a number, or {@code null} for the loose list. */
    private ResultActions move(Player player, long questId, String questlineId) throws Exception {
        return mvc.perform(patch("/api/me/quests/{id}", questId).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"questlineId": %s}
                        """.formatted(questlineId)));
    }

    /** Like {@link #move}, and just before the quest {@code beforeQuestId} in that list. */
    private ResultActions moveBefore(Player player, long questId, String questlineId, long beforeQuestId)
            throws Exception {
        return mvc.perform(patch("/api/me/quests/{id}", questId).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"questlineId": %s, "beforeQuestId": %d}
                        """.formatted(questlineId, beforeQuestId)));
    }

    private ResultActions finish(Player player, long questlineId) throws Exception {
        return mvc.perform(post("/api/me/questlines/{id}/finish", questlineId).session(player.session()).with(csrf()));
    }

    private ResultActions fail(Player player, long questlineId) throws Exception {
        return mvc.perform(post("/api/me/questlines/{id}/fail", questlineId).session(player.session()).with(csrf()));
    }

    /** A questline whose one quest is done: ready to be finished. */
    private long doneQuestline(Player player, String title) throws Exception {
        long questlineId = newQuestline(player, title);
        players.completeQuest(player, questIn(player, title + ": the step", questlineId)).andExpect(status().isOk());
        return questlineId;
    }

    private ResultActions questlines(Player player) throws Exception {
        return mvc.perform(get("/api/me/questlines").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions looseQuests(Player player) throws Exception {
        return mvc.perform(get("/api/me/quests").session(player.session())).andExpect(status().isOk());
    }

    private long allXp(Player player) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }
}
