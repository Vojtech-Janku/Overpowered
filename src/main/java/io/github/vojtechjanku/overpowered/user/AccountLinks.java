package io.github.vojtechjanku.overpowered.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The one-time links sent by email (V39). A link holds a random token and the database only its
 * SHA-256 hash; a plain hash is enough, because nobody can guess 256 random bits.
 *
 * <p>Every method runs in its caller's transaction. {@link AccountMail} sends the email once that
 * transaction is saved.
 */
@Component
class AccountLinks {

    enum Purpose {
        CONFIRM_EMAIL(Duration.ofDays(1)),
        RESET_PASSWORD(Duration.ofHours(1));

        private final Duration validFor;

        Purpose(Duration validFor) {
            this.validFor = validFor;
        }
    }

    /** A link to send. The only place that ever holds the token itself. */
    record NewLink(Purpose purpose, String username, String email, String token) { }

    record UsedLink(long userId, String email) { }

    /** Nobody can fill a stranger's mailbox through the game: one address gets this many links an hour. */
    private static final int LINKS_PER_HOUR = 6;

    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    AccountLinks(JdbcClient jdbc, ApplicationEventPublisher events, Clock clock) {
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    /** False if this address has had its links for this hour. */
    boolean canSendTo(String email) {
        return jdbc.sql("""
                SELECT count(*) < :limit FROM account_link
                WHERE lower(email) = lower(:email) AND created_at > :hourAgo
                """)
                .param("limit", LINKS_PER_HOUR)
                .param("email", email)
                .param("hourAgo", OffsetDateTime.now(clock).minusHours(1))
                .query(Boolean.class)
                .single();
    }

    /** Sends a new link to {@code email}. */
    void send(Purpose purpose, long userId, String username, String email) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        jdbc.sql("DELETE FROM account_link WHERE expires_at < :dayAgo")
                .param("dayAgo", now.minusDays(1))
                .update();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("""
                INSERT INTO account_link (token_hash, user_id, purpose, email, created_at, expires_at)
                VALUES (:hash, :userId, :purpose, :email, :now, :expiresAt)
                """)
                .param("hash", hash(token))
                .param("userId", userId)
                .param("purpose", purpose.name())
                .param("email", email)
                .param("now", now)
                .param("expiresAt", now.plus(purpose.validFor))
                .update();
        events.publishEvent(new NewLink(purpose, username, email, token));
    }

    /** Uses the link up. Empty if there is no such link, or it was used, replaced or is too old. */
    Optional<UsedLink> use(Purpose purpose, String token) {
        // One UPDATE both checks and ends it, so of two requests at once only one gets through.
        return jdbc.sql("""
                UPDATE account_link SET ended_at = :now
                WHERE token_hash = :hash AND purpose = :purpose AND ended_at IS NULL AND expires_at > :now
                RETURNING user_id, email
                """)
                .param("now", OffsetDateTime.now(clock))
                .param("hash", hash(token))
                .param("purpose", purpose.name())
                .query(UsedLink.class)
                .optional();
    }

    /** From now on none of the player's links of this kind works. */
    void end(Purpose purpose, long userId) {
        jdbc.sql("UPDATE account_link SET ended_at = :now WHERE user_id = :userId AND purpose = :purpose AND ended_at IS NULL")
                .param("now", OffsetDateTime.now(clock))
                .param("userId", userId)
                .param("purpose", purpose.name())
                .update();
    }

    /** The address the player has been sent a link to and has not confirmed yet. */
    Optional<String> unconfirmedEmail(long userId) {
        return jdbc.sql("""
                SELECT email FROM account_link
                WHERE user_id = :userId AND purpose = 'CONFIRM_EMAIL' AND ended_at IS NULL AND expires_at > :now
                ORDER BY created_at DESC LIMIT 1
                """)
                .param("userId", userId)
                .param("now", OffsetDateTime.now(clock))
                .query(String.class)
                .optional();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has SHA-256
        }
    }
}
