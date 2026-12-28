package io.github.vojtechjanku.overpowered.market;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * The market, called the Agora on the pages; the code keeps the plain word.
 * Gear for gold, looks only. Five items of each group are for sale; an item no longer sold stays
 * with the players who bought it, and one dropped by a boss is seen only by those who have it.
 * Gold is a ledger like XP: the balance is the sum of gold_event, so every coin can be explained,
 * and a purchase is one more (negative) row.
 */
@Service
public class MarketService {

    private final AppUserRepository users;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public MarketService(AppUserRepository users, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record MarketView(boolean open, int opensOnDay, int dayNumber, long gold, List<ItemView> items) { }

    /**
     * An item as this player sees it. {@code buff} is a joke, never a number; null for most items.
     * {@code name} is null for all but loot. {@code forSale} is false for an item the Agora no
     * longer sells, or never did, which only its owners see. {@code art} names its drawing, the
     * picture and the layer the avatar wears; null for an item no longer sold. {@code droppedBy} is
     * the boss an item comes from, and such an item has no price (0); null for the rest.
     */
    public record ItemView(int id, String slot, String category, String name, String description, String buff,
                           int price, boolean nod, boolean owned, boolean equipped, boolean forSale, String art,
                           String droppedBy) { }

    public record Purchase(long gold, ItemView item) { }

    public record EquippedItem(int itemId, String slot, String name, String description, String art) { }

    /** An item a boss dropped, for the card that tells the player about it. */
    public record Loot(int itemId, String slot, String name, String description, String art, String bossName) { }

    /** The slots in the order the Market and the avatar list them. */
    private static final String SLOT_ORDER =
            "array_position(ARRAY['WEAPON', 'SHIELD', 'ARMOUR', 'HEAD', 'CLOTHES', 'GEAR', 'EFFECT'], i.slot::text)";

    private static final String ITEMS = """
            SELECT i.id, i.slot, i.category, i.name, i.description, i.buff, COALESCE(i.price, 0) AS price, i.nod,
                   p.user_id IS NOT NULL AS owned, COALESCE(p.equipped, false) AS equipped, i.for_sale, i.art,
                   b.name AS dropped_by
            FROM item i
            LEFT JOIN boss b ON b.code = i.boss_code
            LEFT JOIN player_item p ON p.item_id = i.id AND p.user_id = :userId
            """;

    /**
     * The groups cheapest first, so the cheapest item is the first one on the page; a slot's price
     * is the same for all its items. Ties fall back to the slot order.
     */
    private static final String CHEAPEST_FIRST =
            "MIN(i.price) OVER (PARTITION BY i.slot), " + SLOT_ORDER + ", i.id";

    /** The Market opens on the player's third day: the game first, the shopping later. */
    public static boolean isOpen(int dayNumber) {
        return dayNumber >= Rewards.MARKET_OPENS_ON_DAY;
    }

    @Transactional(readOnly = true)
    public MarketView market(long userId) {
        int dayNumber = dayNumberOf(users.findById(userId).orElseThrow());
        boolean open = isOpen(dayNumber);
        List<ItemView> items = !open ? List.of()
                : jdbc.sql(ITEMS + "WHERE i.for_sale OR p.user_id IS NOT NULL ORDER BY " + CHEAPEST_FIRST)
                        .param("userId", userId)
                        .query(ItemView.class)
                        .list();
        return new MarketView(open, Rewards.MARKET_OPENS_ON_DAY, dayNumber, goldOf(userId), items);
    }

    /**
     * Buys an item. Under the player's lock: the balance check and the payment cannot interleave
     * with another purchase, so eight taps on "buy" charge once and gold never goes below zero.
     * An item already owned comes back with 200 and costs nothing, like any other repeat, even
     * one no longer sold; one no longer sold and not owned is a conflict. The unique index on (user_id, item_id) of the payments is the backstop.
     */
    @Transactional
    public Purchase buy(long userId, int itemId) {
        playerLock.lock(userId);
        if (!isOpen(dayNumberOf(users.findById(userId).orElseThrow()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The Agora opens on your day %d".formatted(Rewards.MARKET_OPENS_ON_DAY));
        }
        ItemView item = item(userId, itemId);
        long gold = goldOf(userId);
        if (item.owned()) {
            return new Purchase(gold, item);
        }
        if (!item.forSale()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This item is not for sale");
        }
        if (gold < item.price()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough gold");
        }
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        jdbc.sql("""
                INSERT INTO gold_event (user_id, amount, source, item_id, created_at)
                VALUES (:userId, :amount, 'PURCHASE', :itemId, :now)
                """)
                .param("userId", userId)
                .param("amount", -item.price())
                .param("itemId", itemId)
                .param("now", now)
                .update();
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, bought_at)
                VALUES (:userId, :itemId, :slot, :now)
                """)
                .param("userId", userId)
                .param("itemId", itemId)
                .param("slot", item.slot())
                .param("now", now)
                .update();
        return new Purchase(gold - item.price(), item(userId, itemId));
    }

    /**
     * Wears an owned item, taking off whatever was in its slot. Two statements, not one: Postgres
     * checks a unique index row by row, so a single UPDATE that sets one row true and another false
     * can trip over player_item_one_per_slot halfway. The lock keeps two equips from interleaving.
     */
    @Transactional
    public ItemView equip(long userId, int itemId) {
        playerLock.lock(userId);
        ItemView item = ownedItem(userId, itemId);
        jdbc.sql("UPDATE player_item SET equipped = false WHERE user_id = :userId AND slot = :slot AND item_id <> :itemId")
                .param("userId", userId)
                .param("slot", item.slot())
                .param("itemId", itemId)
                .update();
        setEquipped(userId, itemId, true);
        seen(userId, itemId);
        return item(userId, itemId);
    }

    @Transactional
    public ItemView unequip(long userId, int itemId) {
        playerLock.lock(userId);
        ownedItem(userId, itemId);
        setEquipped(userId, itemId, false);
        return item(userId, itemId);
    }

    /** The oldest loot the player hasn't seen yet, if any. */
    @Transactional(readOnly = true)
    public Optional<Loot> newLoot(long userId) {
        return jdbc.sql("""
                SELECT i.id AS item_id, i.slot, i.name, i.description, i.art, b.name AS boss_name
                FROM player_item p
                JOIN item i ON i.id = p.item_id
                JOIN boss b ON b.code = i.boss_code
                WHERE p.user_id = :userId AND p.unseen
                ORDER BY p.bought_at, i.id
                LIMIT 1
                """)
                .param("userId", userId)
                .query(Loot.class)
                .optional();
    }

    /** The player has seen this loot: its card doesn't come back. */
    @Transactional
    public void seen(long userId, int itemId) {
        jdbc.sql("UPDATE player_item SET unseen = false WHERE user_id = :userId AND item_id = :itemId")
                .param("userId", userId)
                .param("itemId", itemId)
                .update();
    }

    /** What the avatar wears, in slot order. */
    @Transactional(readOnly = true)
    public List<EquippedItem> equipped(long userId) {
        return equipped(List.of(userId)).getOrDefault(userId, List.of());
    }

    /** What each of these players' avatars wears, in slot order. A player who wears nothing is not in it. */
    @Transactional(readOnly = true)
    public Map<Long, List<EquippedItem>> equipped(Collection<Long> userIds) {
        var worn = new HashMap<Long, List<EquippedItem>>();
        if (userIds.isEmpty()) {
            return worn;
        }
        jdbc.sql("""
                SELECT p.user_id, i.id AS item_id, i.slot, i.name, i.description, i.art
                FROM player_item p
                JOIN item i ON i.id = p.item_id
                WHERE p.user_id IN (:userIds) AND p.equipped
                """ + "ORDER BY " + SLOT_ORDER)
                .param("userIds", userIds)
                .query((RowCallbackHandler) row -> worn
                        .computeIfAbsent(row.getLong("user_id"), id -> new ArrayList<>())
                        .add(new EquippedItem(row.getInt("item_id"), row.getString("slot"), row.getString("name"),
                                row.getString("description"), row.getString("art"))));
        return worn;
    }

    /** The balance: everything dropped minus everything spent. */
    public long goldOf(long userId) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM gold_event WHERE user_id = :userId")
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    public int dayNumberOf(AppUser user) {
        return user.dayNumber(user.today(clock));
    }

    private void setEquipped(long userId, int itemId, boolean equipped) {
        jdbc.sql("UPDATE player_item SET equipped = :equipped WHERE user_id = :userId AND item_id = :itemId")
                .param("equipped", equipped)
                .param("userId", userId)
                .param("itemId", itemId)
                .update();
    }

    private ItemView item(long userId, int itemId) {
        return findItem(userId, itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such item"));
    }

    private ItemView ownedItem(long userId, int itemId) {
        ItemView item = item(userId, itemId);
        if (!item.owned()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You don't own this item");
        }
        return item;
    }

    private Optional<ItemView> findItem(long userId, int itemId) {
        return jdbc.sql(ITEMS + "WHERE i.id = :itemId")
                .param("userId", userId)
                .param("itemId", itemId)
                .query(ItemView.class)
                .optional();
    }
}
