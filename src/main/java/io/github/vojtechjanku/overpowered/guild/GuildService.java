package io.github.vojtechjanku.overpowered.guild;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GuildService {

    private final GuildRepository guilds;
    private final GuildMemberRepository members;
    private final JdbcClient jdbc;
    private final Clock clock;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int INVITE_CODE_LENGTH = 8;
    private static final String INVITE_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    public GuildService(GuildRepository guilds, GuildMemberRepository members, JdbcClient jdbc, Clock clock) {
        this.guilds = guilds;
        this.members = members;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** One row of the aura leaderboard. */
    public record LeaderboardEntry(long rank, String displayName, String classCode, long aura) { }

    /**
     * The guild's members ranked by total aura, all time, including aura earned before
     * joining (it's the player's, not the guild's). Members only, 404 otherwise.
     * <ul>
     *   <li>LEFT JOIN and COALESCE: a member without any aura yet is on the board with 0.</li>
     *   <li>RANK() runs after GROUP BY, which is why it can order by the SUM. Ties share a place
     *       and the next place is skipped (1, 2, 2, 4); DENSE_RANK() would give 1, 2, 2, 3.</li>
     *   <li>Ties are listed by name, so the order is stable between requests.</li>
     * </ul>
     */
    @Transactional(readOnly = true)
    public List<LeaderboardEntry> leaderboard(long userId, long guildId) {
        boolean isMember = members.findById(userId)
                .map(m -> m.getGuildId().equals(guildId))
                .orElse(false);
        if (!isMember) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such guild");
        }
        return jdbc.sql("""
                SELECT RANK() OVER (ORDER BY COALESCE(SUM(e.amount), 0) DESC) AS rank,
                       u.display_name, u.class_code, COALESCE(SUM(e.amount), 0) AS aura
                FROM guild_member gm
                JOIN app_user u ON u.id = gm.user_id
                LEFT JOIN xp_event e ON e.user_id = u.id AND e.stat = 'AURA'
                WHERE gm.guild_id = :guildId
                GROUP BY u.id, u.display_name, u.class_code
                ORDER BY rank, u.display_name
                """)
                .param("guildId", guildId)
                .query(LeaderboardEntry.class)
                .list();
    }

    /** A new guild with the creator as its first member, in one transaction: never one without the other. */
    @Transactional
    public GuildResponse create(long userId, String name) {
        requireNoGuild(userId);
        Guild guild = guilds.save(new Guild(name, freeInviteCode(), clock.instant()));
        addMember(userId, guild.getId());
        return GuildResponse.of(guild, 1);
    }

    @Transactional
    public GuildResponse join(long userId, String inviteCode) {
        Guild guild = guilds.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No guild with that invite code"));
        requireNoGuild(userId);
        addMember(userId, guild.getId());
        return GuildResponse.of(guild, members.countByGuildId(guild.getId()));
    }

    /** Only the membership goes; the player's hits and aura are their history and stay. */
    @Transactional
    public void leave(long userId) {
        members.delete(membershipOf(userId));
    }

    @Transactional(readOnly = true)
    public GuildResponse guildOf(long userId) {
        Guild guild = guilds.findById(membershipOf(userId).getGuildId()).orElseThrow();
        return GuildResponse.of(guild, members.countByGuildId(guild.getId()));
    }

    /** The player's guild, or empty: for the status, where no guild is not an error. */
    @Transactional(readOnly = true)
    public Optional<GuildResponse> findGuildOf(long userId) {
        return members.findById(userId)
                .flatMap(m -> guilds.findById(m.getGuildId()))
                .map(guild -> GuildResponse.of(guild, members.countByGuildId(guild.getId())));
    }

    /**
     * A code no guild has yet. A collision is rare but possible, so check and draw again. Two
     * creators drawing the same new code at the same instant would still both pass the check;
     * {@code UNIQUE (invite_code)} stops the second, as a 500. Rare enough to accept.
     */
    private String freeInviteCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = generateInviteCode();
            if (!guilds.existsByInviteCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("No free invite code after 5 attempts");
    }

    private String generateInviteCode() {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
            result.append( INVITE_CODE_ALPHABET.charAt( RANDOM.nextInt(INVITE_CODE_ALPHABET.length() ) ) );
        }
        return result.toString();
    }

    private GuildMember membershipOf(long userId) {
        return members.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "You are not in a guild"));
    }

    private void requireNoGuild(long userId) {
        if (members.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already in a guild");
        }
    }

    /**
     * The check above gives the friendly 409; the primary key on guild_member is the guarantee.
     * Two requests at the same moment can both pass the check, and the second then breaks the key.
     * The flush makes that happen here, inside the try, instead of at commit, where it is a 500.
     */
    private void addMember(long userId, long guildId) {
        try {
            members.saveAndFlush(new GuildMember(userId, guildId, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already in a guild");
        }
    }
}
