package io.github.vojtechjanku.overpowered.habit;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.habit.HabitController.HabitRequest;
import io.github.vojtechjanku.overpowered.habit.HabitController.HabitResponse;
import io.github.vojtechjanku.overpowered.habit.HabitController.StarterHabitResponse;
import io.github.vojtechjanku.overpowered.habit.HabitController.TodayHabitResponse;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

@Service 
public class HabitService {

    private final HabitRepository habits;
    private final HabitInstanceRepository habitInstances;
    private final AppUserRepository users;
    private final ActivityService activityService;
    private final JdbcClient jdbc;
    private final Clock clock;

	public HabitService(HabitRepository habits, HabitInstanceRepository habitInstances, 
                        AppUserRepository users, ActivityService activityService, JdbcClient jdbc, Clock clock) {
        this.habits = habits;
        this.habitInstances = habitInstances;
        this.users = users;
        this.activityService = activityService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public HabitResponse create(HabitRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        BigDecimal threshold = new BigDecimal(1);
        String frequency = "DAILY";
        Instant now = clock.instant();
		var habit = new Habit(me.id(), request.title(), request.description(), request.activityTypeCode(),
                            threshold, frequency, true, now);
        var saved = habits.saveAndFlush(habit); 

        // TODO Auto-generated method stub
		throw new UnsupportedOperationException("Unimplemented method 'tap'");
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

    @Transactional 
    public HabitResponse setActive(Long habitId, boolean isActive, AppUserPrincipal me) {
        Optional<Habit> habit = habits.findById(habitId);
        if (habit.isPresent()) habit.get().setActive(isActive);
        
        // TODO Auto-generated method stub
		throw new UnsupportedOperationException("Unimplemented method 'tap'");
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

}
