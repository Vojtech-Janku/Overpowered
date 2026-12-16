package io.github.vojtechjanku.overpowered.skill;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.guild.GuildMember;
import io.github.vojtechjanku.overpowered.guild.GuildMemberRepository;
import io.github.vojtechjanku.overpowered.guild.RaidService;
import io.github.vojtechjanku.overpowered.progression.LevelCurve;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Class skills. The charge is never stored: it is the Aura the player gained since their last use,
 * read from the xp_event ledger, so there is no counter to keep in step with it. Losses don't
 * drain it, and Aura beyond a full charge doesn't carry over to a second use.
 */
@Service
public class SkillService {

    private final AppUserRepository users;
    private final GuildMemberRepository members;
    private final RaidService raids;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public SkillService(AppUserRepository users, GuildMemberRepository members, RaidService raids,
                        PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.members = members;
        this.raids = raids;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The player's skill: its charge (up to {@code full}) and whether it can be used. */
    public record SkillView(Skill code, int charge, int full, boolean ready) { }

    /** A use: the skill as it is afterwards, and what the use paid and dealt. */
    public record SkillResult(SkillView skill, Reward reward) { }

    @Transactional(readOnly = true)
    public SkillView view(long userId) {
        Skill skill = Skill.of(users.findById(userId).orElseThrow().getClassCode());
        int charge = charge(userId);
        return new SkillView(skill, Math.min(charge, Rewards.SKILL_CHARGE), Rewards.SKILL_CHARGE,
                charge >= Rewards.SKILL_CHARGE);
    }

    /**
     * Uses the player's skill on their guild's boss. Under the player lock, so a double tap finds
     * the charge spent by the first and gets a 409, not a second hit. The use records the player's
     * newest xp_event id, and the next charge counts from above it.
     */
    @Transactional
    public SkillResult use(long userId) {
        playerLock.lock(userId);
        Skill skill = Skill.of(users.findById(userId).orElseThrow().getClassCode());
        long guildId = members.findById(userId)
                .map(GuildMember::getGuildId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "A skill needs a guild"));
        if (raids.activeRaid(guildId).isEmpty()) {
            throw noBoss();
        }
        if (charge(userId) < Rewards.SKILL_CHARGE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not charged yet");
        }

        Instant now = clock.instant();
        long skillUseId = record(userId, guildId, skill, now);

        Reward reward = Reward.NOTHING;
        if (skill.scalingStat().isPresent()) {
            int damage = Rewards.SKILL_BASE_DAMAGE
                    + Rewards.SKILL_DAMAGE_PER_LEVEL * level(userId, skill.scalingStat().get());
            // Another member may have landed the killing blow since the check above: then the
            // whole use rolls back, and the charge stays for the next boss.
            var hit = raids.hit(userId, guildId, null, skillUseId, damage, now).orElseThrow(SkillService::noBoss);
            reward = new Reward(List.of(), hit.killingBlow() ? Rewards.KILLING_BLOW_AURA : 0, 0, hit.damage(),
                    hit.killingBlow());
        }
        return new SkillResult(view(userId), reward);
    }

    private static ResponseStatusException noBoss() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "No boss to fight");
    }

    private long record(long userId, long guildId, Skill skill, Instant now) {
        return jdbc.sql("""
                        INSERT INTO skill_use (user_id, guild_id, skill_code, charged_through, created_at)
                        VALUES (:userId, :guildId, :skillCode,
                                (SELECT COALESCE(MAX(id), 0) FROM xp_event WHERE user_id = :userId), :now)
                        RETURNING id
                        """)
                .param("userId", userId)
                .param("guildId", guildId)
                .param("skillCode", skill.name())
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

    /**
     * The Aura gained since the last use, uncapped: every positive Aura event newer than the
     * {@code charged_through} id the last use recorded (all of them before a first use).
     */
    int charge(long userId) {
        return jdbc.sql("""
                        SELECT COALESCE(SUM(amount), 0) FROM xp_event
                        WHERE user_id = :userId AND stat = 'AURA' AND amount > 0
                          AND id > COALESCE((SELECT charged_through FROM skill_use
                                             WHERE user_id = :userId ORDER BY id DESC LIMIT 1), 0)
                        """)
                .param("userId", userId)
                .query(Integer.class)
                .single();
    }
}
