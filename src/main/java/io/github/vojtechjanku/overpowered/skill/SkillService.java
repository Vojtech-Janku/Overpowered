package io.github.vojtechjanku.overpowered.skill;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

/**
 * Class skills. The charge is never stored: it is the Aura the player gained since their last use,
 * read from the xp_event ledger, so there is no counter to keep in step with it. Losses don't
 * drain it, and Aura beyond a full charge doesn't carry over to a second use.
 */
@Service
public class SkillService {

    private final AppUserRepository users;
    private final JdbcClient jdbc;

    public SkillService(AppUserRepository users, JdbcClient jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    /** The player's skill: its charge (up to {@code full}) and whether it can be used. */
    public record SkillView(Skill code, int charge, int full, boolean ready) { }

    @Transactional(readOnly = true)
    public SkillView view(long userId) {
        Skill skill = Skill.of(users.findById(userId).orElseThrow().getClassCode());
        int charge = charge(userId);
        return new SkillView(skill, Math.min(charge, Rewards.SKILL_CHARGE), Rewards.SKILL_CHARGE,
                charge >= Rewards.SKILL_CHARGE);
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
