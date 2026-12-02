package io.github.vojtechjanku.overpowered.progression;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import io.github.vojtechjanku.overpowered.guild.RaidService;
import io.github.vojtechjanku.overpowered.guild.RaidService.RaidSummary;
import io.github.vojtechjanku.overpowered.habit.HabitService;
import io.github.vojtechjanku.overpowered.habit.TodayHabit;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

@Service 
public class StatusService {

    private final AppUserRepository users;
    private final HabitService habitService;
    private final RaidService raidService;
    private final JdbcClient jdbc;

    public StatusService(AppUserRepository users, HabitService habitService, RaidService raidService,
                         JdbcClient jdbc) {
        this.users = users;
        this.habitService = habitService;
        this.raidService = raidService;
        this.jdbc = jdbc;
    }

    /** {@code raid} is null for a player without a guild. */
    public record StatusResponse(String classCode, List<StatLevel> stats, List<TodayHabit> habits,
                                 RaidSummary raid) { }
    public record StatLevel(String code, long totalXp, int level, long xpIntoLevel, long xpForNextLevel) { }
    public record StatTotal(String code, long totalXp) {}

    public StatusResponse status(long userId) {
        List<StatTotal> totals = jdbc.sql("""
                SELECT s.code, COALESCE(SUM(e.amount), 0) AS total_xp
                FROM stat s
                LEFT JOIN xp_event e ON e.stat = s.code AND e.user_id = :userId
                GROUP BY s.code
                ORDER BY s.code
                """)
                .param("userId", userId)
                .query(StatTotal.class)
                .list();

        List<StatLevel> stats = totals.stream().map(t -> {
                    var level = LevelCurve.of(t.totalXp());
                    return new StatLevel(t.code(), t.totalXp(), level.level(),
                            level.xpIntoLevel(), level.xpForNextLevel());
                })
                .toList();
        List<TodayHabit> habits = habitService.todayInstances(userId);
        String classCode = users.findById(userId).orElseThrow().getClassCode();
        // A member opening the app creates this week's raid if nobody has yet, like the raid page.
        RaidSummary raid = raidService.summaryFor(userId).orElse(null);
        return new StatusResponse(classCode, stats, habits, raid);
    }


    
}
