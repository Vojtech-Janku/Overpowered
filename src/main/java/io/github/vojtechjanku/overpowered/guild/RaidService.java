package io.github.vojtechjanku.overpowered.guild;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The weekly raid: one boss per guild per week, created lazily the first time anyone needs it.
 * Read and written with SQL, not JPA: the hit (step 7) is a single atomic UPDATE, and an entity
 * would only be a stale copy of a row that other transactions keep changing.
 */
@Service
public class RaidService {

    private final GuildMemberRepository members;
    private final JdbcClient jdbc;
    private final Clock clock;

    private static final LocalDate BOSS_SEED_DATE = LocalDate.of(2026, 11, 30);  

    public RaidService(GuildMemberRepository members, JdbcClient jdbc, Clock clock) {
        this.members = members;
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
        return view(currentRaid(guildId));
    }

    /**
     * This week's raid id for the guild, created if it doesn't exist yet. Two members at the same
     * moment: both INSERTs run, {@code UNIQUE (guild_id, week_start)} lets one win and makes the
     * other do nothing, and both then read the same row. Max HP is fixed here, from the member
     * count at this moment; a player who joins mid-week doesn't change it.
     */
    @Transactional
    public long currentRaid(long guildId) {
        LocalDate week = weekStart(clock);
        jdbc.sql("""
                INSERT INTO raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
                SELECT :guildId, :weekStart, b.code, b.hp_per_member * m.members, b.hp_per_member * m.members, 'ACTIVE'
                FROM boss b, (SELECT COUNT(*) AS members FROM guild_member WHERE guild_id = :guildId) m
                WHERE b.code = :bossCode
                ON CONFLICT (guild_id, week_start) DO NOTHING
                """)
                .param("guildId", guildId)
                .param("weekStart", week)
                .param("bossCode", pickBoss(week))
                .update();

        return jdbc.sql("SELECT id FROM raid WHERE guild_id = :guildId AND week_start = :weekStart")
                .param("guildId", guildId)
                .param("weekStart", week)
                .query(Long.class)
                .single();
    }

    private int bossCount() {
        return jdbc.sql("SELECT COUNT(*) FROM boss").query(Integer.class).single();
    } 

    /**
     * Which boss the guild meets this week. Rotation goes by week so that the bosses are common for all players
     */
    private String pickBoss(LocalDate weekStart) {
        int bossCount = bossCount();
        if (bossCount == 0) 
                throw new IllegalStateException( "The boss pool is empty: seed the boss table in a migration");
        long offset = Math.floorMod( ChronoUnit.WEEKS.between(BOSS_SEED_DATE, weekStart), bossCount );
        return jdbc.sql("SELECT code FROM boss ORDER BY code LIMIT 1 OFFSET :offset")
                .param("offset", offset)
                .query(String.class)
                .single();
    }

    private RaidResponse view(long raidId) {
        RaidRow raid = jdbc.sql("""
                SELECT r.id, r.week_start, b.name AS boss_name, b.tagline AS boss_tagline,
                       r.max_hp, r.hp_remaining, r.status
                FROM raid r
                JOIN boss b ON b.code = r.boss_code
                WHERE r.id = :raidId
                """)
                .param("raidId", raidId)
                .query(RaidRow.class)
                .single();

        List<RaidResponse.Hit> hits = jdbc.sql("""
                SELECT u.display_name, h.damage, h.killing_blow, h.created_at
                FROM raid_hit h
                JOIN app_user u ON u.id = h.user_id
                WHERE h.raid_id = :raidId
                ORDER BY h.created_at, h.id
                """)
                .param("raidId", raidId)
                .query(RaidResponse.Hit.class)
                .list();

        return new RaidResponse(raid.id(), raid.weekStart(), raid.bossName(), raid.bossTagline(),
                raid.maxHp(), raid.hpRemaining(), raid.status(), hits);
    }

    private record RaidRow(Long id, LocalDate weekStart, String bossName, String bossTagline,
                           int maxHp, int hpRemaining, String status) { }
}
