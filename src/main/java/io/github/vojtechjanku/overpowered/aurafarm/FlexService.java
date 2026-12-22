package io.github.vojtechjanku.overpowered.aurafarm;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Flexes: short posts about something just done. A flex earns its author Aura, and one more for
 * every kudos from a guildmate. Plain SQL: the feed is a query over three tables, and the kudos
 * relies on the primary key to stay one per person.
 */
@Service
public class FlexService {

    /** The feed is the guild's latest news, not an archive. */
    private static final int FEED_SIZE = 7;

    private final AppUserRepository users;
    private final PlayerLock playerLock;
    private final JdbcClient jdbc;
    private final Clock clock;

    public FlexService(AppUserRepository users, PlayerLock playerLock, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.playerLock = playerLock;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** {@code aura} is what the flex itself earned: FLEX_AURA, or 0 past the day's paid flexes. */
    public record FlexView(long id, String authorName, String authorClass, boolean mine, String text,
                           OffsetDateTime createdAt, long kudos, boolean kudosByMe, int aura) { }

    /**
     * Whose flexes a player sees: their own and those of their guild's members now. Someone who
     * left the guild drops out of the feed, and their old flexes with them.
     */
    private static final String FEED = """
            SELECT f.id, u.display_name AS author_name, u.class_code AS author_class,
                   f.user_id = :me AS mine, f.text, f.created_at,
                   (SELECT COUNT(*) FROM kudos k WHERE k.flex_id = f.id) AS kudos,
                   EXISTS (SELECT 1 FROM kudos k WHERE k.flex_id = f.id AND k.giver_id = :me) AS kudos_by_me,
                   COALESCE((SELECT e.amount FROM xp_event e WHERE e.flex_id = f.id AND e.source = 'FLEX'), 0) AS aura
            FROM flex f
            JOIN app_user u ON u.id = f.user_id
            WHERE (f.user_id = :me
                   OR f.user_id IN (SELECT mate.user_id FROM guild_member mate
                                    JOIN guild_member mine ON mine.guild_id = mate.guild_id
                                    WHERE mine.user_id = :me))
            """;

    @Transactional(readOnly = true)
    public List<FlexView> feed(long userId) {
        return jdbc.sql(FEED + "ORDER BY f.created_at DESC, f.id DESC LIMIT :limit")
                .param("me", userId)
                .param("limit", FEED_SIZE)
                .query(FlexView.class)
                .list();
    }

    /**
     * Posts a flex; the first PAID_FLEXES_PER_DAY of the player's day earn Aura. Under the
     * player's lock, so two flexes at the same moment cannot both be the third.
     */
    @Transactional
    public FlexView post(long userId, String text) {
        playerLock.lock(userId);
        LocalDate today = users.findById(userId).orElseThrow().today(clock);
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);

        int postedToday = jdbc.sql("SELECT COUNT(*) FROM flex WHERE user_id = :userId AND day = :today")
                .param("userId", userId)
                .param("today", today)
                .query(Integer.class)
                .single();
        long flexId = jdbc.sql("""
                INSERT INTO flex (user_id, text, day, created_at)
                VALUES (:userId, :text, :today, :now)
                RETURNING id
                """)
                .param("userId", userId)
                .param("text", text.strip())
                .param("today", today)
                .param("now", now)
                .query(Long.class)
                .single();
        if (postedToday < Rewards.PAID_FLEXES_PER_DAY) {
            jdbc.sql("""
                    INSERT INTO xp_event (user_id, stat, amount, source, flex_id, created_at)
                    VALUES (:userId, 'AURA', :amount, 'FLEX', :flexId, :now)
                    """)
                    .param("userId", userId)
                    .param("amount", Rewards.FLEX_AURA)
                    .param("flexId", flexId)
                    .param("now", now)
                    .update();
        }
        return inFeed(userId, flexId).orElseThrow();
    }

    /**
     * One kudos per person per flex, and Aura for its author with it. No lock and no "given
     * already?" query: the primary key (flex_id, giver_id) decides. Of several identical
     * requests, one inserts; the others wait for it, then insert nothing and pay nothing.
     */
    @Transactional
    public FlexView kudos(long userId, long flexId) {
        FlexView flex = inFeed(userId, flexId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such flex"));
        if (flex.mine()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot give kudos to your own flex");
        }
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
        int given = jdbc.sql("""
                INSERT INTO kudos (flex_id, giver_id, created_at)
                VALUES (:flexId, :giverId, :now)
                ON CONFLICT DO NOTHING
                """)
                .param("flexId", flexId)
                .param("giverId", userId)
                .param("now", now)
                .update();
        if (given == 1) {
            jdbc.sql("""
                    INSERT INTO xp_event (user_id, stat, amount, source, flex_id, from_user_id, created_at)
                    SELECT f.user_id, 'AURA', :amount, 'KUDOS', f.id, :giverId, :now
                    FROM flex f
                    WHERE f.id = :flexId
                      AND EXISTS (SELECT 1 FROM xp_event p WHERE p.flex_id = f.id AND p.source = 'FLEX')
                    """)
                    .param("amount", Rewards.KUDOS_AURA)
                    .param("giverId", userId)
                    .param("flexId", flexId)
                    .param("now", now)
                    .update();
        }
        return inFeed(userId, flexId).orElseThrow();
    }

    /** The flex as this player sees it, or empty if it isn't in their feed. */
    private Optional<FlexView> inFeed(long userId, long flexId) {
        return jdbc.sql(FEED + "AND f.id = :flexId")
                .param("me", userId)
                .param("flexId", flexId)
                .query(FlexView.class)
                .optional();
    }
}
