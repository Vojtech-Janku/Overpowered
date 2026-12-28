package io.github.vojtechjanku.overpowered.activity;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.guild.RaidService;
import io.github.vojtechjanku.overpowered.guild.RaidService.Blow;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.LevelCurve;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.progression.StatXp;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Records one thing a player did and pays for it: the XP, the gold drop and the hit on the
 * guild's boss, all in one transaction. Called by the habit, quest, mission and Monastery
 * services; there is no endpoint that grants XP directly.
 */
@Service
public class ActivityService {

    private final ActivityRepository activities;
    private final XpEventRepository xpEvents;
    private final RaidService raids;
    private final PetrificationService petrification;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public ActivityService(ActivityRepository activities, XpEventRepository xpEvents, RaidService raids,
                           PetrificationService petrification, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.activities = activities;
        this.xpEvents = xpEvents;
        this.raids = raids;
        this.petrification = petrification;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * What was done. {@code requestKey} names the thing itself ("quest:42"), so a retry, a double
     * tap or a second device all arrive with the same key and are recognised as one completion.
     * {@code day} is the player's local date, worked out once by the caller. {@code streak} is how
     * many times in a row a habit was done before this one.
     */
    public record Completion(ActivityKind kind, String title, Difficulty difficulty, Set<Stat> stats,
                             LocalDate day, String requestKey, Long habitInstanceId, Long questId,
                             boolean goalTap, int streak) {

        /** Everything but a habit: nothing else has a streak. */
        public Completion(ActivityKind kind, String title, Difficulty difficulty, Set<Stat> stats,
                          LocalDate day, String requestKey, Long habitInstanceId, Long questId) {
            this(kind, title, difficulty, stats, day, requestKey, habitInstanceId, questId, false, 0);
        }

        public static Completion habit(long instanceId, String title, Difficulty difficulty,
                                       Collection<Stat> stats, LocalDate day, int streak) {
            return new Completion(ActivityKind.HABIT, title, difficulty, Set.copyOf(stats), day,
                    "habit-instance:" + instanceId, instanceId, null, false, streak);
        }

        /**
         * One tap of a goal habit's day. The client names each tap, so a resent tap is the same
         * completion and every new one is another.
         */
        public static Completion goalHabitTap(long instanceId, UUID tapId, String title, Difficulty difficulty,
                                              Collection<Stat> stats, LocalDate day, int streak) {
            return new Completion(ActivityKind.HABIT, title, difficulty, Set.copyOf(stats), day,
                    "habit-tap:" + tapId, instanceId, null, true, streak);
        }

        public static Completion quest(long questId, String title, Difficulty difficulty,
                                       Collection<Stat> stats, LocalDate day) {
            return new Completion(ActivityKind.QUEST, title, difficulty, Set.copyOf(stats), day,
                    "quest:" + questId, null, questId);
        }

        public static Completion mission(String text, Stat stat, LocalDate day) {
            return new Completion(ActivityKind.MISSION, text, null, Set.of(stat), day,
                    "mission:" + day, null, null);
        }

        public static Completion practice(String title, LocalDate day) {
            return new Completion(ActivityKind.PRACTICE, title, null, Set.of(), day,
                    "practice:" + day, null, null);
        }

        /** A name-based UUID: the same key always gives the same id. */
        public UUID requestId() {
            return UUID.nameUUIDFromBytes(requestKey.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** {@code created} is false for a repeat; the reward is then the one paid the first time. */
    public record Result(Activity activity, boolean created, Reward reward) { }

    /** What a completion pays, worked out before anything is written. */
    private record Pay(List<StatXp> xp, int gold, int aura) {
        static final Pay NOTHING = new Pay(List.of(), 0, 0);
    }

    private record XpTotals(long strength, long intelligence, long dexterity, long tenacity, boolean magicClass) { }

    /**
     * Records the completion once and pays for it, or returns the one already recorded.
     *
     * <p>The player's row is locked first, so one player's completions run one at a time: two
     * identical requests arriving together would otherwise both find nothing and both insert.
     * The second now waits, then finds the first one's activity and gets the same answer.
     * {@code UNIQUE (user_id, client_request_id)} and the partial unique indexes from V8 are the
     * backstop. The hit on the boss joins this transaction: if it fails, nothing was paid.
     * A petrified player can complete nothing: 409.
     */
    @Transactional
    public Result complete(long userId, Completion completion) {
        playerLock.lock(userId);
        UUID requestId = completion.requestId();
        var existing = activities.findByUserIdAndClientRequestId(userId, requestId);
        if (existing.isPresent()) {
            return new Result(existing.get(), false, rewardOf(existing.get().getId()));
        }
        petrification.requireFlesh(userId);

        // The levels the rewards depend on, as they stood before this activity paid anything.
        XpTotals before = xpTotals(userId);
        Pay pay = payFor(userId, completion, before);
        // Postgres keeps microseconds. Cut the rest now, so the first answer shows the same time
        // as every repeat, which reads it back from the row.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Activity saved = activities.saveAndFlush(new Activity(userId, completion.kind(), completion.title(),
                completion.difficulty(), completion.day(), requestId, now,
                completion.habitInstanceId(), completion.questId(), completion.goalTap()));

        int statXp = 0;
        for (StatXp xp : pay.xp()) {
            xpEvents.save(new XpEvent(userId, xp.stat().name(), xp.amount(), "ACTIVITY", saved.getId(), now));
            statXp += xp.amount();
        }
        if (pay.aura() != 0) {
            // Only today's mission and the day's first practice pay Aura; the source names which.
            xpEvents.save(new XpEvent(userId, "AURA", pay.aura(), completion.kind().name(), saved.getId(), now));
        }
        if (pay.gold() > 0) {
            dropGold(userId, saved.getId(), pay.gold(), now);
        }
        // Nothing paid means no hit, whatever the levels.
        if (statXp > 0) {
            raids.hitForActivity(userId, saved.getId(), blow(statXp, completion.streak(), before), now);
        }
        return new Result(saved, true, rewardOf(saved.getId()));
    }

    /**
     * How hard an activity hits: its stat XP plus the better of the weapon (STR) and magic (INT)
     * level, never Aura. The better one also makes the hit physical or magical; while they are even,
     * the class does. A habit's streak adds to it, and Tenacity sets how much it can add.
     */
    private static Blow blow(int statXp, int streak, XpTotals before) {
        int fight = levelOf(Math.max(before.strength(), before.intelligence()));
        int streakDamage = Math.min(streak, Rewards.STREAK_DAMAGE_LIMIT
                + Rewards.STREAK_DAMAGE_PER_TEN_LEVEL * levelOf(before.tenacity()));
        boolean magical = before.intelligence() > before.strength()
                || before.intelligence() == before.strength() && before.magicClass();
        return new Blow(statXp + fight + streakDamage, streakDamage, magical);
    }

    /** The rules of what each kind pays; the numbers themselves are in {@link Rewards}. */
    private Pay payFor(long userId, Completion completion, XpTotals before) {
        int dexBonus = levelOf(before.dexterity()) / Rewards.DEX_LEVELS_PER_BONUS_GOLD;
        Difficulty difficulty = completion.difficulty();
        return switch (completion.kind()) {
            case HABIT -> doneOn(userId, ActivityKind.HABIT, completion.day()) < Rewards.PAID_HABITS_PER_DAY
                    ? new Pay(difficulty.xpFor(completion.stats()), difficulty.gold() + dexBonus, 0)
                    : Pay.NOTHING;
            case QUEST -> doneOn(userId, ActivityKind.QUEST, completion.day()) < Rewards.PAID_QUESTS_PER_DAY
                    ? new Pay(difficulty.xpFor(completion.stats()), difficulty.gold() + dexBonus, 0)
                    : Pay.NOTHING;
            case MISSION -> new Pay(List.of(new StatXp(completion.stats().iterator().next(), Rewards.MISSION_XP)),
                    Rewards.MISSION_GOLD + dexBonus, Rewards.MISSION_AURA);
            case PRACTICE -> new Pay(List.of(), 0, Rewards.PRACTICE_AURA);
            case LOG -> throw new IllegalArgumentException("LOG activities are history only");
        };
    }

    /** Habits or quests already done on the player's day. Under the player's lock, so two can't both be the 10th. */
    private int doneOn(long userId, ActivityKind kind, LocalDate day) {
        return jdbc.sql("SELECT COUNT(*) FROM activity WHERE user_id = :userId AND kind = :kind AND day = :day")
                .param("userId", userId)
                .param("kind", kind.name())
                .param("day", day)
                .query(Integer.class)
                .single();
    }

    /** The player's total XP in the stats whose levels change a reward, and whether their class fights with magic. */
    private XpTotals xpTotals(long userId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(amount) FILTER (WHERE stat = 'STR'), 0) AS strength,
                       COALESCE(SUM(amount) FILTER (WHERE stat = 'INT'), 0) AS intelligence,
                       COALESCE(SUM(amount) FILTER (WHERE stat = 'DEX'), 0) AS dexterity,
                       COALESCE(SUM(amount) FILTER (WHERE stat = 'TEN'), 0) AS tenacity,
                       EXISTS (SELECT 1 FROM app_user u JOIN player_class c ON c.code = u.class_code
                               WHERE u.id = :userId AND c.main_stat = 'INT') AS magic_class
                FROM xp_event
                WHERE user_id = :userId AND stat IN ('STR', 'INT', 'DEX', 'TEN')
                """)
                .param("userId", userId)
                .query(XpTotals.class)
                .single();
    }

    private static int levelOf(long totalXp) {
        return LevelCurve.of(totalXp).level();
    }

    private void dropGold(long userId, long activityId, int amount, Instant now) {
        jdbc.sql("""
                INSERT INTO gold_event (user_id, amount, source, activity_id, created_at)
                VALUES (:userId, :amount, 'ACTIVITY', :activityId, :now)
                """)
                .param("userId", userId)
                .param("amount", amount)
                .param("activityId", activityId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private record Totals(int aura, int gold, int damage, int streakDamage, boolean magical, boolean killingBlow) { }

    /**
     * The reward read back from the rows the activity wrote, for the first answer and every
     * repeat alike: the two cannot differ, and nothing is paid a second time to show it.
     */
    public Reward rewardOf(long activityId) {
        List<StatXp> xp = jdbc.sql("""
                SELECT e.stat, e.amount
                FROM xp_event e
                JOIN stat s ON s.code = e.stat
                WHERE e.activity_id = :activityId AND e.stat <> 'AURA'
                ORDER BY s.position
                """)
                .param("activityId", activityId)
                .query(StatXp.class)
                .list();
        Totals totals = jdbc.sql("""
                SELECT (SELECT COALESCE(SUM(amount), 0) FROM xp_event
                        WHERE activity_id = :activityId AND stat = 'AURA') AS aura,
                       (SELECT COALESCE(SUM(amount), 0) FROM gold_event WHERE activity_id = :activityId) AS gold,
                       (SELECT COALESCE(SUM(damage), 0) FROM raid_hit WHERE activity_id = :activityId) AS damage,
                       (SELECT COALESCE(SUM(streak_damage), 0) FROM raid_hit WHERE activity_id = :activityId)
                           AS streak_damage,
                       EXISTS (SELECT 1 FROM raid_hit WHERE activity_id = :activityId AND magical) AS magical,
                       EXISTS (SELECT 1 FROM raid_hit WHERE activity_id = :activityId AND killing_blow) AS killing_blow
                """)
                .param("activityId", activityId)
                .query(Totals.class)
                .single();
        return new Reward(xp, totals.aura(), totals.gold(), totals.damage(), totals.streakDamage(), totals.magical(),
                totals.killingBlow());
    }
}
