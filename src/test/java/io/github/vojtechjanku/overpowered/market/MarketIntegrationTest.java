package io.github.vojtechjanku.overpowered.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import org.springframework.test.web.servlet.ResultActions;

/**
 * The Market: closed until day 3, five items of each group for sale, cheapest group first, paid
 * from the gold ledger, one payment per item however often "buy" is pressed, and one item worn per
 * slot. An item that is not for sale is seen only by whoever has it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MarketIntegrationTest {

    private static final int REQUESTS = 8;

    /** A weapon the Agora sold once and sells no more. */
    private static final String ANCHOR = "A ship's anchor on a chain, swung as a weapon.";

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
    void theMarketIsClosedBeforeDayThree() throws Exception {
        var player = players.register("FIGHTER");
        players.registeredDaysAgo(player, 1);
        earnGold(player, 3);

        mvc.perform(get("/api/market").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.opensOnDay").value(3))
                .andExpect(jsonPath("$.dayNumber").value(2))
                .andExpect(jsonPath("$.gold").value(60))
                .andExpect(jsonPath("$.items.length()").value(0));
        buy(player, gear(0)).andExpect(status().isConflict());

        assertThat(players.gold(player)).isEqualTo(60);
    }

    @Test
    void onDayThreeTheMarketOpens() throws Exception {
        var player = players.register("FIGHTER");
        players.registeredDaysAgo(player, 2);

        mvc.perform(get("/api/market").session(player.session()))
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.dayNumber").value(3))
                .andExpect(jsonPath("$.items[0].slot").value("GEAR"))
                .andExpect(jsonPath("$.items[0].owned").value(false))
                .andExpect(jsonPath("$.items[?(@.buff != null)].description")
                        .value("A helmet with two long curved horns."));
    }

    @Test
    void theAgoraSellsFiveOfEachGroupCheapestFirst() throws Exception {
        var player = openMarket();

        String body = mvc.perform(get("/api/market").session(player.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(35))
                .andReturn().getResponse().getContentAsString();

        List<Boolean> forSale = JsonPath.read(body, "$.items[*].forSale");
        assertThat(forSale).hasSize(35).containsOnly(true);
        Map<String, Integer> groups = new LinkedHashMap<>();
        for (String slot : JsonPath.<List<String>>read(body, "$.items[*].slot")) {
            groups.merge(slot, 1, Integer::sum);
        }
        assertThat(groups.keySet()).containsExactly("GEAR", "CLOTHES", "HEAD", "SHIELD", "WEAPON", "ARMOUR", "EFFECT");
        assertThat(groups.values()).containsOnly(5);
        // Each item names its drawing: its picture here and the layer the avatar wears.
        assertThat(JsonPath.<List<String>>read(body, "$.items[*].art")).hasSize(35).doesNotContainNull()
                .doesNotHaveDuplicates().contains("lantern-pole", "horned-helmet", "drifting-sparks");
    }

    @Test
    void anItemNoLongerSoldCannotBeBought() throws Exception {
        var player = openMarket();
        earnGold(player, 6);

        buy(player, itemDescribed(ANCHOR)).andExpect(status().isConflict());

        assertThat(players.gold(player)).isEqualTo(120);
        assertThat(owned(player)).isZero();
    }

    @Test
    void anItemBoughtBeforeStaysWithItsOwner() throws Exception {
        var player = openMarket();
        earnGold(player, 6);
        int anchor = itemDescribed(ANCHOR);
        boughtBeforeItWasRetired(player, anchor);

        mvc.perform(get("/api/market").session(player.session()))
                .andExpect(jsonPath("$.items.length()").value(36))
                .andExpect(jsonPath("$.items[?(@.id == " + anchor + ")].owned").value(true))
                .andExpect(jsonPath("$.items[?(@.id == " + anchor + ")].forSale").value(false));
        equip(player, anchor).andExpect(status().isOk()).andExpect(jsonPath("$.equipped").value(true));
        buy(player, anchor).andExpect(status().isOk()).andExpect(jsonPath("$.gold").value(0));
        assertThat(players.gold(player)).isZero();

        var other = openMarket();
        mvc.perform(get("/api/market").session(other.session()))
                .andExpect(jsonPath("$.items.length()").value(35))
                .andExpect(jsonPath("$.items[?(@.id == " + anchor + ")]").isEmpty());
    }

    @Test
    void buyingPaysFromTheLedger() throws Exception {
        var player = openMarket();
        earnGold(player, 3);
        int lantern = gear(0);

        buy(player, lantern)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gold").value(60 - 50))
                .andExpect(jsonPath("$.item.id").value(lantern))
                .andExpect(jsonPath("$.item.owned").value(true))
                .andExpect(jsonPath("$.item.equipped").value(false));

        assertThat(players.gold(player)).isEqualTo(10);
    }

    @Test
    void notEnoughGoldIsAConflict() throws Exception {
        var player = openMarket();
        earnGold(player, 2);

        buy(player, gear(0)).andExpect(status().isConflict());

        assertThat(players.gold(player)).isEqualTo(40);
        assertThat(owned(player)).isZero();
    }

    @Test
    void anUnknownItemIsNotFound() throws Exception {
        var player = openMarket();

        buy(player, 999_999).andExpect(status().isNotFound());
    }

    @Test
    void eightPurchasesOfOneItemAtOnceChargeOnce() throws Exception {
        var player = openMarket();
        // 120 gold: enough for two of the item, so only the lock stops a second payment.
        earnGold(player, 6);
        int item = gear(0);

        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(REQUESTS)) {
            var start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return buy(player, item).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (var future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).containsOnly(200);
        assertThat(players.gold(player)).isEqualTo(120 - 50);
        assertThat(owned(player)).isEqualTo(1);
    }

    @Test
    void oneItemIsWornPerSlot() throws Exception {
        var player = openMarket();
        earnGold(player, 5);
        int lantern = gear(0);
        int other = gear(1);
        buy(player, lantern).andExpect(status().isOk());
        buy(player, other).andExpect(status().isOk());

        equip(player, lantern).andExpect(status().isOk()).andExpect(jsonPath("$.equipped").value(true));
        equip(player, other).andExpect(status().isOk()).andExpect(jsonPath("$.equipped").value(true));

        assertThat(equipped(player)).containsExactly(other);
        mvc.perform(get("/api/me/status").session(player.session()))
                .andExpect(jsonPath("$.equipped.length()").value(1))
                .andExpect(jsonPath("$.equipped[0].itemId").value(other))
                .andExpect(jsonPath("$.equipped[0].slot").value("GEAR"))
                .andExpect(jsonPath("$.equipped[0].art").value(artOf(other)));

        mvc.perform(post("/api/market/items/{id}/unequip", other).session(player.session()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipped").value(false));
        assertThat(equipped(player)).isEmpty();
    }

    @Test
    void anItemNotOwnedCannotBeWorn() throws Exception {
        var player = openMarket();

        equip(player, gear(0)).andExpect(status().isConflict());
    }

    @Test
    void theMarketNeedsALogin() throws Exception {
        mvc.perform(get("/api/market")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/market/items/1/buy").with(csrf())).andExpect(status().isUnauthorized());
    }

    /** A player on day 3, the day the Market opens. */
    private Player openMarket() throws Exception {
        var player = players.register("FIGHTER");
        players.registeredDaysAgo(player, 2);
        return player;
    }

    /** 20 gold for each HARD quest; Strength only, so no Dexterity bonus. */
    private void earnGold(Player player, int hardQuests) throws Exception {
        for (int i = 0; i < hardQuests; i++) {
            players.doQuest(player, "HARD", "[\"STR\"]").andExpect(status().isOk());
        }
    }

    private String artOf(int itemId) {
        return jdbc.sql("SELECT art FROM item WHERE id = :id").param("id", itemId).query(String.class).single();
    }

    /** The n-th item of the GEAR slot for sale; they all cost 50. */
    private int gear(int n) {
        return jdbc.sql("SELECT id FROM item WHERE slot = 'GEAR' AND price = 50 AND for_sale ORDER BY id OFFSET :n LIMIT 1")
                .param("n", n)
                .query(Integer.class)
                .single();
    }

    private int itemDescribed(String description) {
        return jdbc.sql("SELECT id FROM item WHERE description = :description")
                .param("description", description)
                .query(Integer.class)
                .single();
    }

    /** The purchase as the Agora wrote it back when the item was still sold: the payment and the item. */
    private void boughtBeforeItWasRetired(Player player, int itemId) {
        jdbc.sql("""
                INSERT INTO gold_event (user_id, amount, source, item_id, created_at)
                SELECT :userId, -price, 'PURCHASE', id, now() FROM item WHERE id = :itemId
                """)
                .param("userId", player.id())
                .param("itemId", itemId)
                .update();
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, bought_at)
                SELECT :userId, id, slot, now() FROM item WHERE id = :itemId
                """)
                .param("userId", player.id())
                .param("itemId", itemId)
                .update();
    }

    private ResultActions buy(Player player, int itemId) throws Exception {
        return mvc.perform(post("/api/market/items/{id}/buy", itemId).session(player.session()).with(csrf()));
    }

    private ResultActions equip(Player player, int itemId) throws Exception {
        return mvc.perform(post("/api/market/items/{id}/equip", itemId).session(player.session()).with(csrf()));
    }

    private long owned(Player player) {
        return jdbc.sql("SELECT COUNT(*) FROM player_item WHERE user_id = :userId")
                .param("userId", player.id())
                .query(Long.class)
                .single();
    }

    private List<Integer> equipped(Player player) {
        return jdbc.sql("SELECT item_id FROM player_item WHERE user_id = :userId AND equipped")
                .param("userId", player.id())
                .query(Integer.class)
                .list();
    }
}
