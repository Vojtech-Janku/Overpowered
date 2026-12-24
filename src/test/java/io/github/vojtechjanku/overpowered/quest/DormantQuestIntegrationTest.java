package io.github.vojtechjanku.overpowered.quest;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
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
 * Dormant quests: ones the player means to do, but not now. They are off every other list and
 * can't be done until the player wakes them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DormantQuestIntegrationTest {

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
    void aDormantQuestIsOffTheListUntilItIsWoken() throws Exception {
        var player = players.register("BARD");
        long piano = players.newQuest(player, "Restore the piano", "HARD", "[\"DEX\"]");
        long shelf = players.newQuest(player, "Hang the shelf", "EASY", "[]");

        sleep(player, piano)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DORMANT"));
        open(player).andExpect(jsonPath("$[*].title", contains("Hang the shelf")));
        dormant(player)
                .andExpect(jsonPath("$[*].title", contains("Restore the piano")))
                .andExpect(jsonPath("$[0].difficulty").value("HARD"))
                .andExpect(jsonPath("$[0].stats", contains("DEX")));

        change(player, piano, """
                {"beforeQuestId": %d}
                """.formatted(shelf))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        open(player).andExpect(jsonPath("$[*].title", contains("Restore the piano", "Hang the shelf")));
        dormant(player).andExpect(jsonPath("$", empty()));
        players.completeQuest(player, piano).andExpect(status().isOk());
    }

    @Test
    void aDormantQuestCannotBeDoneOrWageredOnlyDropped() throws Exception {
        var player = players.register("BARD");
        players.newGuild(player, players.register("FIGHTER"));
        long questId = players.newQuest(player, "Learn to sail", "EASY", "[]");
        sleep(player, questId);

        players.completeQuest(player, questId).andExpect(status().isConflict());
        mvc.perform(post("/api/me/quests/{id}/wager", questId).session(player.session()).with(csrf()))
                .andExpect(status().isConflict());
        dormant(player).andExpect(jsonPath("$[*].title", contains("Learn to sail")));

        mvc.perform(delete("/api/me/quests/{id}", questId).session(player.session()).with(csrf()))
                .andExpect(status().isNoContent());
        dormant(player).andExpect(jsonPath("$", empty()));
    }

    /** It leaves its questline, which can then finish without it, and may wake up in another. */
    @Test
    void aQuestLeavesItsQuestlineToSleepAndCanWakeUpInOne() throws Exception {
        var player = players.register("BARD");
        long album = newQuestline(player, "Record an album");
        long songs = players.newQuest(player, "Write ten songs", "EASY", "[]");
        long cover = players.newQuest(player, "Paint the cover", "EASY", "[]");
        for (long questId : new long[] {songs, cover}) {
            change(player, questId, """
                    {"questlineId": %d}
                    """.formatted(album)).andExpect(status().isOk());
        }

        sleep(player, cover).andExpect(jsonPath("$.questlineId").doesNotExist());
        questlines(player).andExpect(jsonPath("$[0].quests[*].title", contains("Write ten songs")));

        change(player, cover, """
                {"questlineId": %d, "beforeQuestId": %d}
                """.formatted(album, songs)).andExpect(jsonPath("$.status").value("OPEN"));
        questlines(player).andExpect(jsonPath("$[0].quests[*].title", contains("Paint the cover", "Write ten songs")));

        sleep(player, cover);
        players.completeQuest(player, songs).andExpect(status().isOk());
        mvc.perform(post("/api/me/questlines/{id}/finish", album).session(player.session()).with(csrf()))
                .andExpect(status().isOk());
        dormant(player).andExpect(jsonPath("$[*].title", contains("Paint the cover")));
    }

    /** Dormant quests take none of the 30 open places, so waking one needs a free place. */
    @Test
    void dormantQuestsDoNotCountAsOpenButWakingOneNeedsAPlace() throws Exception {
        var player = players.register("BARD");
        long sleeping = players.newQuest(player, "One day", "EASY", "[]");
        sleep(player, sleeping);
        long last = 0;
        for (int i = 1; i <= 30; i++) {
            last = players.newQuest(player, "Quest " + i, "EASY", "[]");
        }

        wake(player, sleeping).andExpect(status().isBadRequest());
        dormant(player).andExpect(jsonPath("$[*].title", contains("One day")));
        // Moving one that is open already takes no new place.
        wake(player, last).andExpect(status().isOk());

        sleep(player, last).andExpect(status().isOk());
        wake(player, sleeping).andExpect(status().isOk());
        open(player).andExpect(jsonPath("$", hasSize(30)));
    }

    @Test
    void dormantQuestsKeepTheOrderTheyArePutIn() throws Exception {
        var player = players.register("BARD");
        long first = players.newQuest(player, "First", "EASY", "[]");
        long second = players.newQuest(player, "Second", "EASY", "[]");
        sleep(player, first);
        sleep(player, second);
        dormant(player).andExpect(jsonPath("$[*].title", contains("First", "Second")));

        change(player, second, """
                {"dormant": true, "beforeQuestId": %d}
                """.formatted(first)).andExpect(status().isOk());
        dormant(player).andExpect(jsonPath("$[*].title", contains("Second", "First")));
    }

    @Test
    void onlyTheOwnersOpenQuestCanGoDormant() throws Exception {
        var player = players.register("BARD");
        var stranger = players.register("FIGHTER");
        long done = players.newQuest(player, "Water the plants", "EASY", "[]");
        players.completeQuest(player, done).andExpect(status().isOk());
        long questId = players.newQuest(player, "Learn to sail", "EASY", "[]");

        sleep(player, done).andExpect(status().isConflict());
        sleep(stranger, questId).andExpect(status().isNotFound());
        dormant(stranger).andExpect(jsonPath("$", empty()));
        // Asleep and in a questline at once: the request contradicts itself.
        change(player, questId, """
                {"dormant": true, "questlineId": %d}
                """.formatted(newQuestline(player, "Go to sea"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/me/quests/dormant")).andExpect(status().isUnauthorized());
    }

    // --- Helpers ------------------------------------------------------------------------------

    private ResultActions change(Player player, long questId, String json) throws Exception {
        return mvc.perform(patch("/api/me/quests/{id}", questId).session(player.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions sleep(Player player, long questId) throws Exception {
        return change(player, questId, """
                {"dormant": true}
                """);
    }

    /** Back to the loose list, last. */
    private ResultActions wake(Player player, long questId) throws Exception {
        return change(player, questId, "{}");
    }

    private ResultActions open(Player player) throws Exception {
        return mvc.perform(get("/api/me/quests").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions dormant(Player player) throws Exception {
        return mvc.perform(get("/api/me/quests/dormant").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions questlines(Player player) throws Exception {
        return mvc.perform(get("/api/me/questlines").session(player.session())).andExpect(status().isOk());
    }

    private long newQuestline(Player player, String title) throws Exception {
        var created = mvc.perform(post("/api/me/questlines").session(player.session()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "%s", "deadline": "%s"}
                                """.formatted(title, LocalDate.now(ZoneId.of("Europe/Prague")).plusDays(7))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.id")).longValue();
    }
}
