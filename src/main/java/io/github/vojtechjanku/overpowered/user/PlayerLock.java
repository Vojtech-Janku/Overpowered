package io.github.vojtechjanku.overpowered.user;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes one player's writes run one at a time. Every write that checks something before it acts
 * (done already? a daily limit reached? enough gold?) takes this lock first, so a second request
 * of the same player waits and then sees what the first one wrote. Different players never wait
 * for each other.
 */
@Component
public class PlayerLock {

    private final JdbcClient jdbc;

    PlayerLock(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Locks the player's row until the transaction ends. MANDATORY because outside a transaction
     * the lock would be released at once. Locking again in the same transaction is free.
     *
     * <p>NO KEY UPDATE, not plain UPDATE: a row written for a player by someone else (the Aura for
     * a boss the guild has beaten) checks that the player exists, and a plain UPDATE lock would
     * make that check wait. The killer waiting for a guildmate who waits for the boss is a deadlock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long userId) {
        jdbc.sql("SELECT id FROM app_user WHERE id = :userId FOR NO KEY UPDATE")
                .param("userId", userId)
                .query(Long.class)
                .single();
    }
}
