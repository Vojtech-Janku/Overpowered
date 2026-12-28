package io.github.vojtechjanku.overpowered.guild;

import java.sql.Types;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.LevelCurve;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

/**
 * The weekly raid: one boss per guild per week, created lazily the first time anyone needs it.
 * Read and written with SQL, not JPA: the hit is a single atomic UPDATE, and an entity
 * would only be a stale copy of a row that other transactions keep changing.
 */
@Service
public class RaidService {

    private final GuildMemberRepository members;
    private final AppUserRepository users;
    private final PetrificationService petrification;
    private final JdbcClient jdbc;
    private final Clock clock;

    private static final LocalDate BOSS_SEED_DATE = LocalDate.of(2026, 11, 30);

    public RaidService(GuildMemberRepository members, AppUserRepository users, PetrificationService petrification,
                       JdbcClient jdbc, Clock clock) {
        this.members = members;
        this.users = users;
        this.petrification = petrification;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Monday 00:00 UTC: one raid week for the whole guild, whatever the members' timezones. */
    public static LocalDate weekStart(Clock clock) {
        return LocalDate.now(clock.withZone(ZoneOffset.UTC))
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** The raid as a member sees it. Not a member: 404, so the guild's existence isn't confirmed. */
    @Transactional
    public RaidResponse raidFor(long userId, long guildId) {
        boolean isMember = members.findById(userId)
                .map(m -> m.getGuildId().equals(guildId))
                .orElse(false);
        if (!isMember) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such guild");
        }
        return view(currentRaid(guildId), userId);
    }

    /** The raid of the player's guild, created if nobody has needed it yet this week; empty without a guild. */
    @Transactional
    public Optional<RaidResponse> raidOf(long userId) {
        return members.findById(userId).map(m -> view(currentRaid(m.getGuildId()), userId));
    }

    /**
     * This week's raid id for the guild, created if it doesn't exist yet. Two members at the same
     * moment: both INSERTs run, {@code UNIQUE (guild_id, week_start)} lets one win and makes the
     * other do nothing, and both then read the same row. Max HP is fixed here, from the members
     * at this moment who can fight: not the petrified ones, but never for fewer than one. A player
     * who joins or wakes mid-week doesn't change it.
     */
    @Transactional
    public long currentRaid(long guildId) {
        LocalDate week = weekStart(clock);
        jdbc.sql("""
                INSERT INTO raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
                SELECT :guildId, :weekStart, b.code, b.hp_per_member * :fighters, b.hp_per_member * :fighters, 'ACTIVE'
                FROM boss b
                WHERE b.code = :bossCode
                ON CONFLICT (guild_id, week_start) DO NOTHING
                """)
                .param("guildId", guildId)
                .param("weekStart", week)
                .param("bossCode", pickBoss(week))
                .param("fighters", fighters(guildId))
                .update();

        return jdbc.sql("SELECT id FROM raid WHERE guild_id = :guildId AND week_start = :weekStart")
                .param("guildId", guildId)
                .param("weekStart", week)
                .query(Long.class)
                .single();
    }

    private int fighters(long guildId) {
        List<Long> ids = members.findByGuildIdOrderByJoinedAt(guildId).stream().map(GuildMember::getUserId).toList();
        return Math.max(1, ids.size() - petrification.statuesAmong(ids).size());
    }

    /**
     * A hit as the player deals it, before the guild raises it. {@code streakDamage} is the part of
     * {@code damage} that a habit's streak added.
     */
    public record Blow(int damage, int streakDamage, boolean magical) {

        /** A hit without a streak in it. */
        public Blow(int damage, boolean magical) {
            this(damage, 0, magical);
        }

        private Blow raisedBy(int percent) {
            int all = raised(damage, percent);
            return new Blow(all, all - raised(damage - streakDamage, percent), magical);
        }

        /** Rounded up, so even a 1 gains something. */
        private static int raised(int damage, int percent) {
            return Math.ceilDiv(damage * (100 + percent), 100);
        }
    }

    /** What one hit did to the boss. */
    public record HitResult(int damage, boolean killingBlow) { }

    /**
     * This week's raid of the guild while it is ACTIVE; empty once the boss is defeated (or, as the
     * job may not have run yet, if the raid is somehow closed already).
     */
    @Transactional
    public Optional<Long> activeRaid(long guildId) {
        long raidId = currentRaid(guildId);
        return jdbc.sql("SELECT id FROM raid WHERE id = :raidId AND status = 'ACTIVE'")
                .param("raidId", raidId)
                .query(Long.class)
                .optional();
    }

    /**
     * Called at the end of {@code ActivityService.complete}, inside its transaction
     * ({@code REQUIRED} joins it), for an activity that paid XP. No guild means no hit.
     */
    @Transactional
    public void hitForActivity(long userId, long activityId, Blow blow, Instant now) {
        members.findById(userId)
                .ifPresent(m -> hit(userId, m.getGuildId(), activityId, null, blow, now));
    }

    /**
     * One hit on this week's boss, caused by a finished activity or by a skill: exactly one of
     * {@code activityId} and {@code skillUseId} is set. The guild's morale and its Inspiring Shout,
     * while it lasts, make every hit land harder, whatever its cause; their percents add up.
     * Returns what was dealt; empty when the boss was already at 0, so nothing landed.
     */
    @Transactional
    public Optional<HitResult> hit(long userId, long guildId, Long activityId, Long skillUseId, Blow blow,
                                   Instant now) {
        long raidId = currentRaid(guildId);
        Blow dealt = blow.raisedBy(morale(guildId).map(RaidResponse.Morale::percent).orElse(0)
                + shout(guildId, now).map(RaidResponse.Buff::percent).orElse(0));

        Optional<Integer> remaining = jdbc.sql("""
                UPDATE raid 
                SET hp_remaining = GREATEST(hp_remaining - :damage, 0),
                    status = CASE WHEN hp_remaining - :damage > 0 THEN status ELSE 'DEFEATED' END
                WHERE id = :raidId AND hp_remaining > 0 
                RETURNING hp_remaining
        """)
        .param("damage", dealt.damage())
        .param("raidId", raidId)
        .query(Integer.class)
        .optional();
        
        if (remaining.isEmpty()) return Optional.empty();
        boolean killingBlow = remaining.get() == 0;
        jdbc.sql("""
                INSERT INTO raid_hit (raid_id, activity_id, skill_use_id, user_id, damage, streak_damage, magical,
                                      killing_blow, created_at)
                VALUES (:raidId, :activityId, :skillUseId, :userId, :damage, :streakDamage, :magical,
                        :killingBlow, :now)    
        """)
        .param("raidId", raidId)
        .param("activityId", activityId, Types.BIGINT)
        .param("skillUseId", skillUseId, Types.BIGINT)
        .param("userId", userId)
        .param("damage", dealt.damage())
        .param("streakDamage", dealt.streakDamage())
        .param("magical", dealt.magical())
        .param("killingBlow", killingBlow)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();

        if (killingBlow) {
            payForDefeat(raidId, guildId, userId, activityId, skillUseId, now);
            dropLoot(raidId, guildId, now);
        }
        return Optional.of(new HitResult(dealt.damage(), killingBlow));
    }

    /**
     * The Aura for a beaten boss: the same for every member of the guild who landed a hit on it,
     * however hard they hit. The one with the killing blow gets no more, but their row also names
     * the activity or the skill use that landed it, so its reward shows the Aura. Hits can't be
     * missed: each one holds the raid's row until it is saved, and this one holds it now. No ON
     * CONFLICT, unlike the daily close: that one is rerun on purpose, while a boss falls once (the
     * atomic UPDATE and raid_one_killing_blow see to it). A duplicate here would be a bug, and it
     * should fail loudly instead of being skipped.
     */
    private void payForDefeat(long raidId, long guildId, long killerId, Long activityId, Long skillUseId,
                              Instant now) {
        jdbc.sql("""
                INSERT INTO xp_event (user_id, stat, amount, source, raid_id, activity_id, skill_use_id, created_at)
                SELECT m.user_id, 'AURA', :amount, 'BOSS_DEFEATED', :raidId,
                       CASE WHEN m.user_id = :killerId THEN CAST(:activityId AS bigint) END,
                       CASE WHEN m.user_id = :killerId THEN CAST(:skillUseId AS bigint) END,
                       :now
                FROM guild_member m
                WHERE m.guild_id = :guildId
                  AND EXISTS (SELECT 1 FROM raid_hit h WHERE h.raid_id = :raidId AND h.user_id = m.user_id)
                """)
                .param("raidId", raidId)
                .param("guildId", guildId)
                .param("killerId", killerId)
                .param("amount", Rewards.BOSS_DEFEATED_AURA)
                .param("activityId", activityId, Types.BIGINT)
                .param("skillUseId", skillUseId, Types.BIGINT)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    /**
     * What the beaten boss leaves behind, if it has anything: one for each member of the guild who
     * landed a hit on it, like the Aura. Whoever has it from an earlier fight gets no second one.
     */
    private void dropLoot(long raidId, long guildId, Instant now) {
        jdbc.sql("""
                INSERT INTO player_item (user_id, item_id, slot, bought_at, unseen)
                SELECT m.user_id, i.id, i.slot, :now, true
                FROM raid r
                JOIN item i ON i.boss_code = r.boss_code
                JOIN guild_member m ON m.guild_id = :guildId
                WHERE r.id = :raidId
                  AND EXISTS (SELECT 1 FROM raid_hit h WHERE h.raid_id = r.id AND h.user_id = m.user_id)
                ON CONFLICT (user_id, item_id) DO NOTHING
                """)
                .param("raidId", raidId)
                .param("guildId", guildId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    /**
     * What yesterday did for the guild: the Charisma of everyone who finished a habit, a quest or a
     * mission makes all of today's hits harder, and the more of them there were, the further each
     * level goes. Yesterday, not today, so that whoever comes first in the morning hits as hard as
     * whoever comes last. It is each member's own yesterday. Empty when nobody
     * finished anything, or none of those who did has a Charisma level.
     */
    private Optional<RaidResponse.Morale> morale(long guildId) {
        List<Long> ids = members.findByGuildIdOrderByJoinedAt(guildId).stream().map(GuildMember::getUserId).toList();
        List<Object[]> yesterdays = users.findAllById(ids).stream()
                .map(user -> new Object[] {user.getId(), user.today(clock).minusDays(1)})
                .toList();
        List<Long> charisma = jdbc.sql("""
                        SELECT COALESCE((SELECT SUM(x.amount) FROM xp_event x
                                         WHERE x.user_id = u.id AND x.stat = 'CHA'), 0)
                        FROM app_user u
                        WHERE u.id IN (SELECT a.user_id FROM activity a
                                       WHERE a.kind IN ('HABIT', 'QUEST', 'MISSION')
                                         AND (a.user_id, a.day) IN (:yesterdays))
                        """)
                .param("yesterdays", yesterdays)
                .query(Long.class)
                .list();
        int fought = charisma.size();
        int levels = charisma.stream().mapToInt(xp -> LevelCurve.of(xp).level()).sum();
        if (levels == 0) return Optional.empty();
        // Rounded up, so the first level already gives something.
        int percent = Math.ceilDiv(levels * fought, Rewards.MORALE_CHA_PER_PERCENT);
        return Optional.of(new RaidResponse.Morale(fought, levels, Math.min(percent, Rewards.MORALE_LIMIT_PERCENT)));
    }

    /**
     * The guild's newest Inspiring Shout that still lasts at {@code now}. A second shout restarts
     * the buff instead of stacking on the first, because only the newest one counts.
     */
    private Optional<RaidResponse.Buff> shout(long guildId, Instant now) {
        Duration lasts = Duration.ofHours(Rewards.SHOUT_HOURS);
        return jdbc.sql("""
                        SELECT u.display_name, s.created_at
                        FROM skill_use s
                        JOIN app_user u ON u.id = s.user_id
                        WHERE s.guild_id = :guildId AND s.skill_code = 'INSPIRING_SHOUT' AND s.created_at > :since
                        ORDER BY s.created_at DESC, s.id DESC
                        LIMIT 1
                        """)
                .param("guildId", guildId)
                .param("since", now.minus(lasts).atOffset(ZoneOffset.UTC))
                .query((rs, row) -> new RaidResponse.Buff(rs.getString("display_name"),
                        rs.getObject("created_at", OffsetDateTime.class).plus(lasts), Rewards.SHOUT_BONUS_PERCENT))
                .optional();
    }

    /**
     * Raids of past weeks that nobody finished escape. One statement for every guild, and
     * idempotent: a second run finds nothing ACTIVE in the past, so the job may run every hour.
     * Defeated raids were closed by their killing blow. A hit can't reach an escaped raid, because
     * currentRaid always picks this week's.
     *
     * @return how many raids escaped, for the log
     */
    @Transactional
    public int escapePastRaids() {
        return jdbc.sql("UPDATE raid SET status = 'ESCAPED' WHERE status = 'ACTIVE' AND week_start < :thisWeek")
                .param("thisWeek", weekStart(clock))
                .update();
    }

    private int bossCount() {
        return jdbc.sql("SELECT COUNT(*) FROM boss WHERE NOT shelved").query(Integer.class).single();
    } 

    /**
     * Which boss the guild meets this week. Rotation goes by week so that the bosses are common for all players.
     * The shelved ones are left out.
     */
    private String pickBoss(LocalDate weekStart) {
        int bossCount = bossCount();
        if (bossCount == 0) 
                throw new IllegalStateException( "The boss pool is empty: seed the boss table in a migration");
        long offset = Math.floorMod( ChronoUnit.WEEKS.between(BOSS_SEED_DATE, weekStart), bossCount );
        return jdbc.sql("SELECT code FROM boss WHERE NOT shelved ORDER BY code LIMIT 1 OFFSET :offset")
                .param("offset", offset)
                .query(String.class)
                .single();
    }

    /** The raid as this player sees it: their own hits say what dealt them, the others' don't. */
    private RaidResponse view(long raidId, long viewerId) {
        RaidRow raid = jdbc.sql("""
                SELECT r.id, r.guild_id, r.week_start, b.code AS boss_code, b.name AS boss_name, b.tagline AS boss_tagline,
                       b.vice AS boss_vice, b.defeated_text AS boss_defeated_text,
                       r.max_hp, r.hp_remaining, r.status
                FROM raid r
                JOIN boss b ON b.code = r.boss_code
                WHERE r.id = :raidId
                """)
                .param("raidId", raidId)
                .query(RaidRow.class)
                .single();

        List<RaidResponse.Hit> hits = jdbc.sql("""
                SELECT u.display_name, s.skill_code,
                       CASE WHEN h.user_id = :viewerId THEN a.title END AS title, h.damage, h.killing_blow, h.created_at
                FROM raid_hit h
                JOIN app_user u ON u.id = h.user_id
                LEFT JOIN activity a ON a.id = h.activity_id
                LEFT JOIN skill_use s ON s.id = h.skill_use_id
                WHERE h.raid_id = :raidId
                ORDER BY h.created_at, h.id
                """)
                .param("raidId", raidId)
                .param("viewerId", viewerId)
                .query(RaidResponse.Hit.class)
                .list();

        Instant now = clock.instant();
        return new RaidResponse(raid.id(), raid.weekStart(), raid.bossCode(), raid.bossName(), raid.bossTagline(),
                raid.bossVice(), raid.bossDefeatedText(), raid.maxHp(), raid.hpRemaining(), raid.status(), hits,
                shout(raid.guildId(), now).orElse(null), morale(raid.guildId()).orElse(null));
    }

    private record RaidRow(Long id, long guildId, LocalDate weekStart, String bossCode, String bossName, String bossTagline,
                           String bossVice, String bossDefeatedText, int maxHp, int hpRemaining, String status) { }
}
