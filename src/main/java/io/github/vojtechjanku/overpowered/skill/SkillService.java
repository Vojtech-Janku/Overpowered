package io.github.vojtechjanku.overpowered.skill;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.guild.GuildMember;
import io.github.vojtechjanku.overpowered.guild.GuildMemberRepository;
import io.github.vojtechjanku.overpowered.guild.RaidService;
import io.github.vojtechjanku.overpowered.guild.RaidService.Blow;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.LevelCurve;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Class skills. The day's first exercise in the Monastery charges the skill: that practice writes a
 * skill_charge row (MonasteryService). The skill is charged when the player's newest charge has no
 * use spending it, and a use records the charge it spent. So a charge holds one use, and charges
 * don't pile up: days of practice without a use still give one.
 */
@Service
public class SkillService {

    private final AppUserRepository users;
    private final GuildMemberRepository members;
    private final RaidService raids;
    private final PetrificationService petrification;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public SkillService(AppUserRepository users, GuildMemberRepository members, RaidService raids,
                        PetrificationService petrification, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.members = members;
        this.raids = raids;
        this.petrification = petrification;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * The player's skill and whether it is charged. {@code practicedToday}: the day's practice is
     * done, so a skill that isn't charged now charges again only tomorrow.
     */
    public record SkillView(Skill code, boolean ready, boolean practicedToday) { }

    /** A use: the skill as it is afterwards, and what the use paid and dealt. */
    public record SkillResult(SkillView skill, Reward reward) { }

    @Transactional(readOnly = true)
    public SkillView view(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        return new SkillView(Skill.of(user.getClassCode()), unspentCharge(userId).isPresent(),
                practicedOn(userId, user.today(clock)));
    }

    /**
     * Uses the player's skill on their guild's boss. Under the player lock, so a double tap finds
     * the charge spent by the first and gets a 409, not a second hit; a practice takes the same lock
     * before it writes a charge. The use records the charge it spent.
     */
    @Transactional
    public SkillResult use(long userId) {
        playerLock.lock(userId);
        petrification.requireFlesh(userId);
        Skill skill = Skill.of(users.findById(userId).orElseThrow().getClassCode());
        long guildId = members.findById(userId)
                .map(GuildMember::getGuildId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "A skill needs a guild"));
        if (raids.activeRaid(guildId).isEmpty()) {
            throw noBoss();
        }
        long chargeActivityId = unspentCharge(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Not charged yet"));

        Instant now = clock.instant();
        long skillUseId = record(userId, guildId, skill, chargeActivityId, now);

        Reward reward = Reward.NOTHING;
        if (skill.scalingStat().isPresent()) {
            int damage = Rewards.SKILL_BASE_DAMAGE
                    + Rewards.SKILL_DAMAGE_PER_LEVEL * level(userId, skill.scalingStat().get());
            boolean magical = skill.scalingStat().get() == Stat.INT;
            // Another member may have landed the killing blow since the check above: then the
            // whole use rolls back, and the charge stays for the next boss.
            var hit = raids.hit(userId, guildId, null, skillUseId, new Blow(damage, magical), now)
                    .orElseThrow(SkillService::noBoss);
            reward = new Reward(List.of(), hit.killingBlow() ? Rewards.BOSS_DEFEATED_AURA : 0, 0, hit.damage(), 0,
                    magical, hit.killingBlow());
        }
        return new SkillResult(view(userId), reward);
    }

    private static ResponseStatusException noBoss() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "No boss to fight");
    }

    private long record(long userId, long guildId, Skill skill, long chargeActivityId, Instant now) {
        return jdbc.sql("""
                        INSERT INTO skill_use (user_id, guild_id, skill_code, charge_activity_id, created_at)
                        VALUES (:userId, :guildId, :skillCode, :chargeActivityId, :now)
                        RETURNING id
                        """)
                .param("userId", userId)
                .param("guildId", guildId)
                .param("skillCode", skill.name())
                .param("chargeActivityId", chargeActivityId)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query(Long.class)
                .single();
    }

    private int level(long userId, Stat stat) {
        long totalXp = jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM xp_event WHERE user_id = :userId AND stat = :stat")
                .param("userId", userId)
                .param("stat", stat.name())
                .query(Long.class)
                .single();
        return LevelCurve.of(totalXp).level();
    }

    /** Whether the player practised in the Monastery on their {@code day}: only that day's first practice charges. */
    private boolean practicedOn(long userId, LocalDate day) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM activity WHERE user_id = :userId AND kind = 'PRACTICE' AND day = :day)")
                .param("userId", userId)
                .param("day", day)
                .query(Boolean.class)
                .single();
    }

    /**
     * The player's newest charge, if no use has spent it: the practice activity it came from.
     * Only the newest counts, so an older charge left unspent never gives a second use.
     */
    private Optional<Long> unspentCharge(long userId) {
        return jdbc.sql("""
                        SELECT newest.activity_id
                        FROM (SELECT activity_id FROM skill_charge
                              WHERE user_id = :userId
                              ORDER BY created_at DESC, activity_id DESC
                              LIMIT 1) newest
                        WHERE NOT EXISTS (SELECT 1 FROM skill_use s WHERE s.charge_activity_id = newest.activity_id)
                        """)
                .param("userId", userId)
                .query(Long.class)
                .optional();
    }
}
