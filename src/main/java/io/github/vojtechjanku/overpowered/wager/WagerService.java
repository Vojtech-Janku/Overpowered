package io.github.vojtechjanku.overpowered.wager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.market.MarketService;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.quest.Quest;
import io.github.vojtechjanku.overpowered.quest.QuestService;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Wagers: a player's own quest with gold staked on it, open to the whole guild for a week. The
 * first guildmate to finish it takes the stake, what the quest pays and Aura. If nobody
 * does, half the stake and the quest come back, so a wager always costs its player something and
 * the guild isn't flooded with them.
 *
 * <p>Lock order, everywhere: the acting player's row first ({@link PlayerLock}), then the wager's.
 * The stake is gold that already left a purse, so gold only ever moves between players here.
 */
@Service
public class WagerService {

    private static final Map<Difficulty, Integer> STAKES = Arrays.stream(Difficulty.values())
            .collect(Collectors.toUnmodifiableMap(Function.identity(), Difficulty::wagerStake));
    private static final Map<Difficulty, Integer> WINNER_AURA = Arrays.stream(Difficulty.values())
            .collect(Collectors.toUnmodifiableMap(Function.identity(), Difficulty::wagerAura));

    private final QuestService quests;
    private final ActivityService activities;
    private final MarketService market;
    private final AppUserRepository users;
    private final PetrificationService petrification;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public WagerService(QuestService quests, ActivityService activities, MarketService market,
                        AppUserRepository users, PetrificationService petrification, PlayerLock playerLock,
                        JdbcClient jdbc, Clock clock) {
        this.quests = quests;
        this.activities = activities;
        this.market = market;
        this.users = users;
        this.petrification = petrification;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * A wager as one player sees it. {@code by} staked the gold; {@code winner} is null until it
     * is won. {@code daysLeft} is rounded up: the last day shows 1. {@code fresh} is news since
     * the player last looked: a guildmate's new wager, or that their own one closed.
     */
    public record WagerView(long id, String title, Difficulty difficulty, List<Stat> stats, String by, int stake,
                            String status, long daysLeft, boolean mine, String winner, boolean wonByMe,
                            boolean fresh) { }

    /**
     * The guild's wagers and what the player needs to know to place one. {@code canPlace} is
     * false without a guildmate to take it; the stakes and the numbers are the rules the page shows.
     */
    public record WagersView(boolean canPlace, Map<Difficulty, Integer> stakes, int days,
                             Map<Difficulty, Integer> winnerAura, List<WagerView> wagers) { }

    /** What the winner gets: the quest's own pay with the stake and the Aura in it. */
    public record WagerWin(WagerView wager, Reward reward) { }

    /** The open wagers of the player's guild, newest first, then those closed in the last day. */
    @Transactional(readOnly = true)
    public WagersView list(long userId) {
        Optional<Long> guildId = guildOf(userId);
        List<WagerView> wagers = guildId.map(id -> views(userId, """
                w.guild_id = :key
                AND (w.status = 'OPEN' AND w.ends_at > :now OR w.closed_at > :dayAgo)
                """, id)).orElse(List.of());
        return new WagersView(guildId.isPresent() && hasGuildmate(guildId.get()), STAKES,
                Rewards.WAGER_DAYS, WINNER_AURA, wagers);
    }

    /** Whether anything among the wagers is new to the player: the dot by the Aura Farm's name. */
    @Transactional(readOnly = true)
    public boolean hasNews(long userId) {
        return list(userId).wagers().stream().anyMatch(WagerView::fresh);
    }

    /**
     * Turns the player's open quest into a wager and takes the stake its difficulty sets. Under
     * the player's lock, so two at once cannot spend the same gold or both be the 4th open one.
     */
    @Transactional
    public WagerView place(long userId, long questId) {
        playerLock.lock(userId);
        petrification.requireFlesh(userId);
        int stake = quests.giveAway(userId, questId).getDifficulty().wagerStake();
        long guildId = guildOf(userId).filter(this::hasGuildmate)
                .orElseThrow(() -> conflict("A wager needs a guildmate to take it"));
        int open = jdbc.sql("SELECT COUNT(*) FROM wager WHERE user_id = :userId AND status = 'OPEN'")
                .param("userId", userId)
                .query(Integer.class)
                .single();
        if (open >= Rewards.MAX_OPEN_WAGERS) {
            throw conflict("At most %d of your wagers can be open".formatted(Rewards.MAX_OPEN_WAGERS));
        }
        if (market.goldOf(userId) < stake) {
            throw conflict("Not enough gold");
        }
        Instant now = clock.instant();
        long wagerId = jdbc.sql("""
                INSERT INTO wager (quest_id, guild_id, user_id, stake, status, created_at, ends_at)
                VALUES (:questId, :guildId, :userId, :stake, 'OPEN', :now, :endsAt)
                RETURNING id
                """)
                .param("questId", questId)
                .param("guildId", guildId)
                .param("userId", userId)
                .param("stake", stake)
                .param("now", utc(now))
                .param("endsAt", utc(now.plus(Duration.ofDays(Rewards.WAGER_DAYS))))
                .query(Long.class)
                .single();
        moveGold(userId, -stake, "WAGER_STAKE", wagerId, now);
        return view(userId, wagerId);
    }

    /**
     * The player finished it. The first one wins: the wager's row is locked, so of several at the
     * same moment one closes it and the rest find it won. The deed is recorded as the winner's own
     * completion of the quest, with its XP, gold and hit on the boss; the stake and the Aura come
     * on top, in the same transaction. The winner asking again gets the same answer.
     */
    @Transactional
    public WagerWin complete(long userId, long wagerId) {
        playerLock.lock(userId);
        WagerRow wager = lockInGuildOf(userId, wagerId);
        if (wager.userId() == userId) {
            throw conflict("Your own wager is for the others to win");
        }
        boolean alreadyWon = wager.winnerId() != null && wager.winnerId() == userId;
        if (!alreadyWon && wager.status().equals("WON")) {
            throw conflict("Someone else finished it first");
        }
        if (!alreadyWon && (wager.status().equals("LAPSED") || !clock.instant().isBefore(wager.endsAt().toInstant()))) {
            throw conflict("This wager is over");
        }

        Quest quest = quests.givenAway(wager.questId());
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        long activityId = activities.complete(userId, Completion.quest(quest.getId(), quest.getTitle(),
                quest.getDifficulty(), quest.getStats(), today)).activity().getId();
        if (!alreadyWon) {
            Instant now = clock.instant();
            jdbc.sql("UPDATE wager SET status = 'WON', winner_id = :userId, closed_at = :now WHERE id = :id")
                    .param("userId", userId)
                    .param("now", utc(now))
                    .param("id", wagerId)
                    .update();
            moveGold(userId, wager.stake(), "WAGER_WON", wagerId, now);
            payAura(userId, quest.getDifficulty().wagerAura(), activityId, today, now);
        }
        // Read back with the Aura in it: that event names the activity. The stake's names the wager.
        return new WagerWin(view(userId, wagerId), activities.rewardOf(activityId).plusGold(wager.stake()));
    }

    /** From now on, nothing among the wagers is new to the player. */
    @Transactional
    public void seen(long userId) {
        jdbc.sql("UPDATE app_user SET wagers_seen_at = :now WHERE id = :userId")
                .param("now", utc(clock.instant()))
                .param("userId", userId)
                .update();
    }

    /** The open wagers whose week is over, for {@link WagerDeadlineJob}. */
    @Transactional(readOnly = true)
    public List<Long> overdue() {
        return jdbc.sql("SELECT id FROM wager WHERE status = 'OPEN' AND ends_at <= :now ORDER BY id")
                .param("now", utc(clock.instant()))
                .query(Long.class)
                .list();
    }

    /** Nobody won it in time: half the stake and the quest go back. Running it again changes nothing. */
    @Transactional
    public void lapse(long wagerId) {
        long owner = jdbc.sql("SELECT user_id FROM wager WHERE id = :id")
                .param("id", wagerId)
                .query(Long.class)
                .single();
        playerLock.lock(owner);
        Instant now = clock.instant();
        jdbc.sql("""
                UPDATE wager SET status = 'LAPSED', closed_at = :now
                WHERE id = :id AND status = 'OPEN' AND ends_at <= :now
                RETURNING quest_id, stake
                """)
                .param("now", utc(now))
                .param("id", wagerId)
                .query((rs, row) -> new Lapsed(rs.getLong("quest_id"), rs.getInt("stake")))
                .optional()
                .ifPresent(lapsed -> {
                    moveGold(owner, lapsed.stake() * Rewards.WAGER_BACK_PERCENT / 100, "WAGER_BACK", wagerId, now);
                    quests.handBack(lapsed.questId());
                });
    }

    private record Lapsed(long questId, int stake) { }

    private record WagerRow(long questId, long userId, int stake, String status, Long winnerId, OffsetDateTime endsAt) { }

    /** The wager, locked until the transaction ends. In another guild: 404, like one that doesn't exist. */
    private WagerRow lockInGuildOf(long userId, long wagerId) {
        return jdbc.sql("""
                SELECT w.quest_id, w.user_id, w.stake, w.status, w.winner_id, w.ends_at
                FROM wager w
                JOIN guild_member m ON m.guild_id = w.guild_id AND m.user_id = :userId
                WHERE w.id = :id
                FOR UPDATE OF w
                """)
                .param("userId", userId)
                .param("id", wagerId)
                .query(WagerRow.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such wager"));
    }

    private void moveGold(long userId, int amount, String source, long wagerId, Instant now) {
        jdbc.sql("""
                INSERT INTO gold_event (user_id, amount, source, wager_id, created_at)
                VALUES (:userId, :amount, :source, :wagerId, :now)
                """)
                .param("userId", userId)
                .param("amount", amount)
                .param("source", source)
                .param("wagerId", wagerId)
                .param("now", utc(now))
                .update();
    }

    /** The winner's Aura, for the first few wins of their day: two friends can't trade wagers for Aura all day. */
    private void payAura(long userId, int amount, long activityId, LocalDate today, Instant now) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, activity_id, created_at)
                SELECT :userId, 'AURA', :amount, 'WAGER', :activityId, :now
                WHERE (SELECT COUNT(*) FROM xp_event e JOIN activity a ON a.id = e.activity_id
                       WHERE e.user_id = :userId AND e.source = 'WAGER' AND a.day = :today) < :paidPerDay
                """)
                .param("userId", userId)
                .param("amount", amount)
                .param("activityId", activityId)
                .param("now", utc(now))
                .param("today", today)
                .param("paidPerDay", Rewards.PAID_WAGERS_PER_DAY)
                .update();
    }

    private Optional<Long> guildOf(long userId) {
        return jdbc.sql("SELECT guild_id FROM guild_member WHERE user_id = :userId")
                .param("userId", userId)
                .query(Long.class)
                .optional();
    }

    private boolean hasGuildmate(long guildId) {
        return jdbc.sql("SELECT COUNT(*) > 1 FROM guild_member WHERE guild_id = :guildId")
                .param("guildId", guildId)
                .query(Boolean.class)
                .single();
    }

    private WagerView view(long userId, long wagerId) {
        return views(userId, "w.id = :key", wagerId).getFirst();
    }

    /** The wagers matching {@code where}, which may use :key, :now and :dayAgo, as this player sees them. */
    private List<WagerView> views(long userId, String where, long key) {
        Instant now = clock.instant();
        return jdbc.sql("""
                SELECT w.id, q.title, q.difficulty, by.display_name AS by_name, w.stake, w.status, w.ends_at,
                       w.user_id = :userId AS mine, winner.display_name AS winner_name,
                       COALESCE(w.winner_id = :userId, false) AS won_by_me,
                       ARRAY(SELECT s.stat_code FROM quest_stat s JOIN stat ON stat.code = s.stat_code
                             WHERE s.quest_id = q.id ORDER BY stat.position) AS stats,
                       CASE WHEN w.user_id = :userId THEN w.closed_at ELSE w.created_at END
                           > COALESCE(me.wagers_seen_at, '-infinity') AS fresh
                FROM wager w
                JOIN quest q ON q.id = w.quest_id
                JOIN app_user by ON by.id = w.user_id
                JOIN app_user me ON me.id = :userId
                LEFT JOIN app_user winner ON winner.id = w.winner_id
                WHERE\s""" + where + """

                ORDER BY w.status <> 'OPEN', w.closed_at DESC, w.created_at DESC, w.id DESC
                """)
                .param("userId", userId)
                .param("key", key)
                .param("now", utc(now))
                .param("dayAgo", utc(now.minus(Duration.ofDays(1))))
                .query((rs, row) -> new WagerView(
                        rs.getLong("id"), rs.getString("title"), Difficulty.valueOf(rs.getString("difficulty")),
                        Arrays.stream((String[]) rs.getArray("stats").getArray()).map(Stat::valueOf).toList(),
                        rs.getString("by_name"), rs.getInt("stake"), rs.getString("status"),
                        daysLeft(now, rs.getObject("ends_at", OffsetDateTime.class).toInstant()),
                        rs.getBoolean("mine"), rs.getString("winner_name"), rs.getBoolean("won_by_me"),
                        rs.getBoolean("fresh")))
                .list();
    }

    private static long daysLeft(Instant now, Instant endsAt) {
        return Math.max(0, Math.ceilDiv(Duration.between(now, endsAt).toSeconds(), Duration.ofDays(1).toSeconds()));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
