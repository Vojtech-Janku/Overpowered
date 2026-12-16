package io.github.vojtechjanku.overpowered.progression;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.guild.GuildResponse;
import io.github.vojtechjanku.overpowered.guild.GuildService;
import io.github.vojtechjanku.overpowered.market.MarketService;
import io.github.vojtechjanku.overpowered.market.MarketService.EquippedItem;
import io.github.vojtechjanku.overpowered.monastery.MonasteryService;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerClass;
import io.github.vojtechjanku.overpowered.user.PlayerClassRepository;

/**
 * The player at a glance, for the header and the navigation of every page. Every number is
 * derived from the ledgers (xp_event, gold_event) when asked; none is stored a second time.
 */
@Service 
public class StatusService {

    private final AppUserRepository users;
    private final PlayerClassRepository classes;
    private final MarketService market;
    private final MonasteryService monastery;
    private final GuildService guilds;
    private final JdbcClient jdbc;
    private final Clock clock;

    public StatusService(AppUserRepository users, PlayerClassRepository classes, MarketService market,
                         MonasteryService monastery, GuildService guilds, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.classes = classes;
        this.market = market;
        this.monastery = monastery;
        this.guilds = guilds;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * {@code cracks} counts the falls, {@code gilded} the falls atoned for: the avatar's armour
     * shows both. {@code fallenDay} and {@code guild} are null when there is none, and
     * {@code silhouette} until the player has picked one. {@code today} is the player's own day, in
     * their time zone, for a page that counts from it.
     */
    public record StatusResponse(String displayName, String classCode, String className, Stat mainStat,
                                 Integer silhouette, long aura, long gold, long cracks, long gilded,
                                 LocalDate fallenDay, int dayNumber, LocalDate today, boolean marketOpen,
                                 List<StatLevel> stats,
                                 List<EquippedItem> equipped, GuildResponse guild) { }

    public record StatLevel(String code, String name, long totalXp, int level, long xpIntoLevel,
                            long xpForNextLevel) { }

    private record StatTotal(String code, String name, long totalXp) { }

    private record AuraTotals(long aura, long cracks, long gilded) { }

    @Transactional(readOnly = true)
    public StatusResponse status(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        PlayerClass playerClass = classes.findById(user.getClassCode()).orElseThrow();
        LocalDate today = user.today(clock);
        int dayNumber = user.dayNumber(today);

        // Every trained stat, those without XP yet included (LEFT JOIN), in the order of the spec.
        List<StatTotal> totals = jdbc.sql("""
                SELECT s.code, s.name, COALESCE(SUM(e.amount), 0) AS total_xp
                FROM stat s
                LEFT JOIN xp_event e ON e.stat = s.code AND e.user_id = :userId
                WHERE s.code <> 'AURA'
                GROUP BY s.code, s.name, s.position
                ORDER BY s.position
                """)
                .param("userId", userId)
                .query(StatTotal.class)
                .list();
        List<StatLevel> stats = totals.stream().map(t -> {
                    var level = LevelCurve.of(t.totalXp());
                    return new StatLevel(t.code(), t.name(), t.totalXp(), level.level(),
                            level.xpIntoLevel(), level.xpForNextLevel());
                })
                .toList();

        AuraTotals aura = jdbc.sql("""
                SELECT COALESCE(SUM(amount), 0) AS aura,
                       COUNT(*) FILTER (WHERE source = 'MISSED_DAY') AS cracks,
                       COUNT(*) FILTER (WHERE source = 'ATONEMENT') AS gilded
                FROM xp_event
                WHERE user_id = :userId AND stat = 'AURA'
                """)
                .param("userId", userId)
                .query(AuraTotals.class)
                .single();

        return new StatusResponse(user.getDisplayName(), playerClass.getCode(), playerClass.getName(),
                playerClass.getMainStat(), user.getSilhouette(), aura.aura(), market.goldOf(userId),
                aura.cracks(), aura.gilded(), monastery.fallenDay(userId, today).orElse(null), dayNumber, today,
                MarketService.isOpen(dayNumber), stats, market.equipped(userId),
                guilds.findGuildOf(userId).orElse(null));
    }
}
