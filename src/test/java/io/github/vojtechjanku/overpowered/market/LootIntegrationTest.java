package io.github.vojtechjanku.overpowered.market;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import io.github.vojtechjanku.overpowered.TestPlayers;
import io.github.vojtechjanku.overpowered.TestPlayers.Player;
import io.github.vojtechjanku.overpowered.TestcontainersConfiguration;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What a beaten boss drops: gear the Agora doesn't sell, to everyone in the guild who landed a hit. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LootIntegrationTest {

    private static final String ROBE = "$.items[?(@.art == 'saint-robe')]";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    TestPlayers players;
    Player alice;
    Player bob;
    Player idle;

    @BeforeEach
    void aGuild() throws Exception {
        players = new TestPlayers(mvc, jdbc);
        alice = players.register("FIGHTER");
        bob = players.register("SORCERER");
        idle = players.register("BARD");
        players.newGuild(alice, bob, idle);
        for (Player player : new Player[] {alice, bob, idle}) players.registeredDaysAgo(player, 5);
    }

    @Test
    void theSaintDropsHisRobeToEveryoneWhoHitHim() throws Exception {
        beat("FLAGELLANT_SAINT");

        for (Player player : new Player[] {alice, bob}) {
            playerStatus(player).andExpect(jsonPath("$.loot.art").value("saint-robe"))
                    .andExpect(jsonPath("$.loot.slot").value("CLOTHES"))
                    .andExpect(jsonPath("$.loot.name").value("Vestments of the Saint"))
                    .andExpect(jsonPath("$.loot.description").isNotEmpty())
                    .andExpect(jsonPath("$.loot.bossName").value("Flagellant saint"))
                    .andExpect(jsonPath("$.equipped").value(empty()));
            market(player).andExpect(jsonPath(ROBE, hasSize(1)))
                    .andExpect(jsonPath(ROBE + ".name").value("Vestments of the Saint"))
                    .andExpect(jsonPath(ROBE + ".owned").value(true))
                    .andExpect(jsonPath(ROBE + ".forSale").value(false))
                    .andExpect(jsonPath(ROBE + ".droppedBy").value("Flagellant saint"));
        }
        playerStatus(idle).andExpect(jsonPath("$.loot").value(nullValue()));
        market(idle).andExpect(jsonPath(ROBE, empty()));
    }

    @Test
    void theLenderDropsHisClockRingWhichIsWornAsAShield() throws Exception {
        beat("LENDER_OF_DAYS");

        playerStatus(bob).andExpect(jsonPath("$.loot.art").value("broken-clock-ring"))
                .andExpect(jsonPath("$.loot.slot").value("SHIELD"))
                .andExpect(jsonPath("$.loot.name").value("The Midnight Toll"))
                .andExpect(jsonPath("$.loot.description").isNotEmpty())
                .andExpect(jsonPath("$.loot.bossName").value("The lender of days"));
        market(idle).andExpect(jsonPath("$.items[?(@.art == 'broken-clock-ring')]", empty()));
    }

    @Test
    void aBossWithoutLootDropsNothing() throws Exception {
        beat("SEALED_KNIGHT");

        playerStatus(bob).andExpect(jsonPath("$.loot").value(nullValue()));
    }

    @Test
    void theNewsIsToldUntilItIsSeenOrTheItemIsWorn() throws Exception {
        beat("FLAGELLANT_SAINT");

        act(alice, "seen").andExpect(status().isNoContent());
        playerStatus(alice).andExpect(jsonPath("$.loot").value(nullValue()));

        act(bob, "equip").andExpect(status().isOk()).andExpect(jsonPath("$.equipped").value(true));
        playerStatus(bob).andExpect(jsonPath("$.loot").value(nullValue()))
                .andExpect(jsonPath("$.equipped[0].art").value("saint-robe"))
                .andExpect(jsonPath("$.equipped[0].name").value("Vestments of the Saint"));
    }

    @Test
    void whoeverHasItAlreadyGetsNoSecondOneAndNoNews() throws Exception {
        jdbc.sql("INSERT INTO player_item (user_id, item_id, slot, bought_at) "
                        + "SELECT :userId, id, slot, now() FROM item WHERE art = 'saint-robe'")
                .param("userId", alice.id()).update();

        beat("FLAGELLANT_SAINT");

        playerStatus(alice).andExpect(jsonPath("$.loot").value(nullValue()));
        playerStatus(bob).andExpect(jsonPath("$.loot.art").value("saint-robe"));
    }

    @Test
    void itCannotBeBought() throws Exception {
        for (int i = 0; i < 5; i++) players.doQuest(idle, "HARD", "[\"CHA\"]");

        act(idle, "buy").andExpect(status().isConflict());
        act(idle, "equip").andExpect(status().isConflict());
        act(idle, "seen").andExpect(status().isNoContent()); // nothing to see, nothing changes
        market(idle).andExpect(jsonPath(ROBE, empty()));
    }

    // --- Helpers ------------------------------------------------------------------------------

    /** Alice hits this week's boss, which is {@code bossCode}, and Bob lands the killing blow. */
    private void beat(String bossCode) throws Exception {
        players.doQuest(alice, "EASY", "[\"STR\"]");
        jdbc.sql("""
                UPDATE raid SET hp_remaining = 1, boss_code = :boss
                WHERE guild_id = (SELECT guild_id FROM guild_member WHERE user_id = :userId)
                """).param("boss", bossCode).param("userId", alice.id()).update();
        players.doQuest(bob, "EASY", "[\"INT\"]").andExpect(jsonPath("$.reward.killingBlow").value(true));
    }

    private ResultActions playerStatus(Player player) throws Exception {
        return mvc.perform(get("/api/me/status").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions market(Player player) throws Exception {
        return mvc.perform(get("/api/market").session(player.session())).andExpect(status().isOk());
    }

    private ResultActions act(Player player, String action) throws Exception {
        int id = jdbc.sql("SELECT id FROM item WHERE art = 'saint-robe'").query(Integer.class).single();
        return mvc.perform(post("/api/market/items/{id}/{action}", id, action).session(player.session()).with(csrf()));
    }
}
