package io.github.vojtechjanku.overpowered.habit;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.habit.HabitController.HabitRequest;
import io.github.vojtechjanku.overpowered.habit.HabitController.StarterHabitResponse;
import io.github.vojtechjanku.overpowered.habit.HabitController.TodayHabitResponse;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

@Service 
public class HabitService {

    private final HabitRepository habits;
    private final HabitInstanceRepository habitInstances;
    private final AppUserRepository users;
    private final ActivityService activityService;
    private final JdbcClient jdbc;
    private final Clock clock;

    private static final int PERFECT_DAY_AURA = 10;
    private static final int MISSED_DAY_AURA = -5;

	public HabitService(HabitRepository habits, HabitInstanceRepository habitInstances, 
                        AppUserRepository users, ActivityService activityService, JdbcClient jdbc, Clock clock) {
        this.habits = habits;
        this.habitInstances = habitInstances;
        this.users = users;
        this.activityService = activityService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record DayResult(int total, int done) { }

    /**
     * A player's own habit. The type must exist, and the threshold must fit the type's day cap,
     * or the habit could never be completed (and one tap a day would mint XP up to any amount).
     */
    @Transactional
    public Habit create(Long userId, HabitRequest request) {
        String unit = jdbc.sql("SELECT unit FROM activity_type WHERE code = :code")
                .param("code", request.activityTypeCode())
                .query(String.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unknown activity type '%s'".formatted(request.activityTypeCode())));

        // The column default doesn't apply: the entity writes every column, null included.
        BigDecimal threshold = request.threshold() == null ? BigDecimal.ONE : request.threshold();
        BigDecimal dayCap = ActivityService.DAY_CAPS.get(unit);
        if (threshold.compareTo(dayCap) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A habit can ask for at most %s %s a day".formatted(dayCap, unit));
        }

        var habit = new Habit(userId, request.title(), request.description(), request.activityTypeCode(),
                threshold, "DAILY", true, clock.instant());
        Habit saved;
        try {
            saved = habits.saveAndFlush(habit);
        } catch( DataIntegrityViolationException e ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, 
                "You already have a habit called '%s'".formatted(request.title()));
        }

        LocalDate today = LocalDate.now(clock.withZone(users.findById(userId).orElseThrow().getTimezone()));
        generateFor(userId, today);
        return saved;
    }

    public void generateFor(Long userId, LocalDate today) {
        jdbc.sql("""
                INSERT INTO habit_instance (habit_id, user_id, period_start, status)
                SELECT id, user_id, :today, 'OPEN'
                FROM habit
                WHERE user_id = :userId AND active
                ON CONFLICT DO NOTHING
                """)
                .param("userId", userId)
                .param("today", today)
                .update();
    }

    public List<StarterHabitResponse> starterHabitsFor(Long userId) {
        var result = jdbc.sql("""
            SELECT sh.title, sh.description, sh.activity_type_code, sh.threshold
            FROM starter_habit as sh JOIN app_user usr ON usr.class_code = sh.class_code
            WHERE usr.id=:userId
        """)
        .param("userId", userId)
        .query(StarterHabitResponse.class)
        .list();
        return result;
    }

    private void checkTitlesInPack(Long userId, List<String> titles) {
        List<String> found = jdbc.sql("""
            SELECT sh.title
            FROM starter_habit as sh JOIN app_user usr ON usr.class_code = sh.class_code
            WHERE usr.id=:userId AND sh.title IN (:titles)
        """)
        .param("userId", userId)
        .param("titles", titles)
        .query(String.class)
        .list();
        List<String> unknown = titles.stream().filter(title -> !found.contains(title)).toList();
        if(!unknown.isEmpty()) 
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, 
                    "Not a starter habit of your class: %s".formatted(unknown));
    }

    @Transactional 
    public void addStarterHabits(Long userId, List<String> titles) {
        checkTitlesInPack(userId, titles);
        jdbc.sql("""
            INSERT INTO habit (user_id, title, description, activity_type_code, threshold, created_at)
            SELECT :userId, sh.title, sh.description, sh.activity_type_code, sh.threshold, :now
            FROM starter_habit as sh JOIN app_user usr ON usr.class_code = sh.class_code
            WHERE usr.id=:userId AND sh.title IN (:titles)
            ON CONFLICT DO NOTHING    
            """)
            .param("userId", userId)
            .param("now", clock.instant().atOffset(ZoneOffset.UTC))
            .param("titles", titles)
            .update();
        LocalDate today = LocalDate.now(clock.withZone(users.findById(userId).orElseThrow().getTimezone()));
        generateFor(userId, today);
    }

    /** Switching off keeps today's instance; the generator skips the habit from tomorrow. */
    @Transactional
    public Habit setActive(Long userId, Long habitId, boolean active) {
        Habit habit = habits.findById(habitId).filter(h -> h.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such habit"));
        habit.setActive(active); // dirty checking writes it on commit, no save needed
        return habit;
    }

    private String getInstanceStatus(Long instanceId) {
        return jdbc.sql("""
            SELECT i.status
            FROM habit_instance i 
            WHERE i.id = :instanceId
            """)
        .param("instanceId", instanceId)
        .query(String.class)
        .single();
    } 

    @Transactional 
    public TodayHabitResponse complete(Long userId, Long instanceId) {
        HabitInstance instance = habitInstances.findById(instanceId).filter(i -> i.getUserId().equals(userId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such habit today"));
		Habit habit = habits.findById(instance.getHabitId()).orElseThrow();
        LocalDate today = LocalDate.now(clock.withZone(users.findById(userId).orElseThrow().getTimezone()));

        if ( instance.getStatus().equals("DONE") ) {
            return new TodayHabitResponse(instanceId, habit.getTitle(), 
                habit.getActivityTypeCode(), habit.getThreshold(), instance.getStatus());
        } else if (instance.getStatus().equals("FAILED")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, 
                "Habit instance is already marked as FAILED");
        } else if (instance.getStatus().equals("OPEN") && !instance.getPeriodStart().equals(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Habit instance is not for today");
        }

        UUID requestId = UUID.nameUUIDFromBytes(
            ("habit-instance:" + instanceId).getBytes(StandardCharsets.UTF_8)
        );            
        activityService.log(userId, habit.getActivityTypeCode(), habit.getThreshold(), requestId, instanceId);
        return new TodayHabitResponse(instanceId, habit.getTitle(), habit.getActivityTypeCode(), 
                                        habit.getThreshold(), getInstanceStatus(instanceId));
	}

    public List<TodayHabitResponse> todayInstances(Long userId) {
        LocalDate today = LocalDate.now(clock.withZone(users.findById(userId).orElseThrow().getTimezone()));
        var todayInstances = jdbc.sql("""
            SELECT i.id AS instance_id, h.title, h.activity_type_code, h.threshold, i.status
            FROM habit_instance i 
            JOIN habit h ON h.id = i.habit_id 
            WHERE i.user_id = :userId AND i.period_start = :today
            ORDER BY h.title
            """)
        .param("userId", userId)
        .param("today", today)
        .query(TodayHabitResponse.class)
        .list();
        return todayInstances;
    }

    private void awardAura(Long userId, Integer amount, String source, 
                    LocalDate yesterday, OffsetDateTime now) {
        jdbc.sql("""
            INSERT INTO xp_event (user_id, stat, amount, source, period_start, created_at)
            VALUES (:userId, 'AURA', :amount, :source, :yesterday, :now)
            ON CONFLICT DO NOTHING
        """)
        .param("userId", userId)
        .param("amount", amount)
        .param("source", source)
        .param("yesterday", yesterday)
        .param("now", now)
        .update();
    }

    @Transactional 
    public void rollOver(Long userId) {
        LocalDate today = LocalDate.now(clock.withZone(users.findById(userId).orElseThrow().getTimezone()));
        LocalDate yesterday = today.minusDays(1);
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);

        jdbc.sql("""
            UPDATE habit_instance 
            SET status = 'FAILED' 
            WHERE user_id = :userId 
            AND status = 'OPEN'
            AND period_start < :today
        """)
        .param("userId", userId)
        .param("today", today)
        .update();

        DayResult result = jdbc.sql("""
            SELECT COUNT(*) AS total, COUNT(*) FILTER (WHERE status = 'DONE') AS done 
            FROM habit_instance 
            WHERE user_id = :userId 
            AND period_start = :yesterday
        """)
        .param("userId", userId)
        .param("yesterday", yesterday)
        .query(DayResult.class)
        .single();

        if (result.total() > 0 && result.done() == result.total()) {
            awardAura(userId, PERFECT_DAY_AURA, "PERFECT_DAY", yesterday, now);
        } else if (result.total() > 0 && result.done() == 0) {
            awardAura(userId, MISSED_DAY_AURA, "MISSED_DAY", yesterday, now);
        }

        generateFor(userId, today);
    }

}
