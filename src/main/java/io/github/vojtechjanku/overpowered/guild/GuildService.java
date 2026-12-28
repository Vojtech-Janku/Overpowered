package io.github.vojtechjanku.overpowered.guild;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.market.MarketService;
import io.github.vojtechjanku.overpowered.market.MarketService.EquippedItem;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;

@Service
public class GuildService {

    private final GuildRepository guilds;
    private final GuildMemberRepository members;
    private final MarketService market;
    private final PetrificationService petrification;
    private final JdbcClient jdbc;
    private final Clock clock;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int INVITE_CODE_LENGTH = 8;
    private static final String INVITE_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    public GuildService(GuildRepository guilds, GuildMemberRepository members, MarketService market,
                        PetrificationService petrification, JdbcClient jdbc, Clock clock) {
        this.guilds = guilds;
        this.members = members;
        this.market = market;
        this.petrification = petrification;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * One member of a guild, as they stand among the others: their avatar and what it wears.
     * {@code silhouette} is null until they pick one. The Aura is all theirs, from before joining too.
     * {@code petrifiedReason} is why a member takes a break, null for one who is awake. {@code me}
     * marks the player who asks.
     */
    public record MemberEntry(String displayName, String classCode, Integer silhouette, long aura,
                              List<EquippedItem> equipped, String petrifiedReason, boolean me) { }

    private record Member(long id, String displayName, String classCode, Integer silhouette, long aura) { }

    /** The guild's members in the order they joined, not ranked by Aura. Members only, 404 otherwise. */
    @Transactional(readOnly = true)
    public List<MemberEntry> members(long userId, long guildId) {
        boolean isMember = members.findById(userId)
                .map(m -> m.getGuildId().equals(guildId))
                .orElse(false);
        if (!isMember) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such guild");
        }
        List<Member> found = jdbc.sql("""
                SELECT u.id, u.display_name, u.class_code, u.silhouette,
                       (SELECT COALESCE(SUM(e.amount), 0) FROM xp_event e
                        WHERE e.user_id = u.id AND e.stat = 'AURA') AS aura
                FROM guild_member gm
                JOIN app_user u ON u.id = gm.user_id
                WHERE gm.guild_id = :guildId
                ORDER BY gm.joined_at, u.id
                """)
                .param("guildId", guildId)
                .query(Member.class)
                .list();
        List<Long> ids = found.stream().map(Member::id).toList();
        Map<Long, List<EquippedItem>> worn = market.equipped(ids);
        Map<Long, String> statues = petrification.statuesAmong(ids);
        return found.stream()
                .map(m -> new MemberEntry(m.displayName(), m.classCode(), m.silhouette(), m.aura(),
                        worn.getOrDefault(m.id(), List.of()), statues.get(m.id()), m.id() == userId))
                .toList();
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
