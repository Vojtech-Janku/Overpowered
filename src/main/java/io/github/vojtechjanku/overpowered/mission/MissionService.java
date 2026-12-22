package io.github.vojtechjanku.overpowered.mission;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

/**
 * Today's mission: small, optional, and the same for everyone on the same date, so friends can
 * talk about it. Which one it is follows from the date alone; nothing is stored until it is done.
 */
@Service
public class MissionService {

    /** The rotation's day 0: the first mission in the table. */
    private static final LocalDate FIRST_MISSION_DAY = LocalDate.of(2026, 11, 30);

    private final ActivityService activityService;
    private final AppUserRepository users;
    private final JdbcClient jdbc;
    private final Clock clock;

    public MissionService(ActivityService activityService, AppUserRepository users, JdbcClient jdbc, Clock clock) {
        this.activityService = activityService;
        this.users = users;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * {@code kind} is KNOW, SKILL, EXPERIENCE, FEAT or CONNECTION, one for each stat but Aura;
     * {@code stat} is the stat its XP goes to.
     */
    public record MissionView(LocalDate day, String kind, Stat stat, String text, boolean done) { }

    public record MissionCompletion(MissionView mission, Reward reward) { }

    /** A row of the mission table. */
    public record Mission(String kind, Stat statCode, String text) { }

    /** The mission of the player's local date. */
    @Transactional(readOnly = true)
    public MissionView today(long userId) {
        LocalDate day = users.findById(userId).orElseThrow().today(clock);
        Mission mission = missionOn(day);
        return new MissionView(day, mission.kind(), mission.statCode(), mission.text(), isDone(userId, day));
    }

    /** Pays once per player's day; a repeat returns the same reward. */
    @Transactional
    public MissionCompletion complete(long userId) {
        LocalDate day = users.findById(userId).orElseThrow().today(clock);
        Mission mission = missionOn(day);
        var result = activityService.complete(userId, Completion.mission(mission.text(), mission.statCode(), day));
        return new MissionCompletion(new MissionView(day, mission.kind(), mission.statCode(), mission.text(), true),
                result.reward());
    }

    /**
     * One mission a day, the kinds taking turns: the first mission of each kind, then the second
     * of each, and so on, a kind leaving the round once it has run out. The kinds keep the order
     * of their first missions in the table. When all missions are used, it starts again. By
     * date, not by player, so everyone whose local date is the same has the same mission.
     */
    public Mission missionOn(LocalDate day) {
        int count = jdbc.sql("SELECT COUNT(*) FROM mission").query(Integer.class).single();
        if (count == 0) {
            throw new IllegalStateException("The mission pool is empty: seed the mission table in a migration");
        }
        long index = Math.floorMod(ChronoUnit.DAYS.between(FIRST_MISSION_DAY, day), count);
        return jdbc.sql("""
                        SELECT kind, stat_code, text FROM mission
                        ORDER BY ROW_NUMBER() OVER (PARTITION BY kind ORDER BY id), MIN(id) OVER (PARTITION BY kind)
                        LIMIT 1 OFFSET :index
                        """)
                .param("index", index)
                .query(Mission.class)
                .single();
    }

    private boolean isDone(long userId, LocalDate day) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM activity WHERE user_id = :userId AND kind = 'MISSION' AND day = :day)")
                .param("userId", userId)
                .param("day", day)
                .query(Boolean.class)
                .single();
    }
}
