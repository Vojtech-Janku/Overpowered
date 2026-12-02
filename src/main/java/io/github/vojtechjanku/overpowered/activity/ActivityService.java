package io.github.vojtechjanku.overpowered.activity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.guild.RaidService;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;

@Service 
public class ActivityService {

     // fields: ActivityRepository, XpEventRepository, JdbcClient, Clock (constructor-injected)

    private final ActivityRepository activities;
    private final XpEventRepository xpEvents;
    private final AppUserRepository users;
    private final RaidService raids;
    private final JdbcClient jdbc;
    private final Clock clock;
    private static final Map<String, BigDecimal> CAPS = Map.of(
        "km", new BigDecimal("500"),
        "min", new BigDecimal("600"),
        "reps", new BigDecimal("100"),
        "times", new BigDecimal("1000"));
    private static final BigDecimal OVERKILL_FACTOR = new BigDecimal("2");
    private static final int OVERKILL_AURA = 3;
    public static final Map<String, BigDecimal> DAY_CAPS = Map.of(
        "km", new BigDecimal("50"), "min", new BigDecimal("480"),
        "reps", new BigDecimal("500"), "times", new BigDecimal("5"));

    public ActivityService(ActivityRepository activities, XpEventRepository xpEvents, AppUserRepository users,
                            RaidService raids, JdbcClient jdbc, Clock clock) {
        this.activities = activities;
        this.xpEvents = xpEvents;
        this.users = users;
        this.raids = raids;
        this.jdbc =jdbc;
        this.clock = clock;
    }

    /**
     * Overkill: the activity completed a habit with at least twice its threshold. One event per
     * activity however many habits it overkilled; UNIQUE (activity_id, source, stat) holds that
     * (widened in V5, so the same activity can also earn a KILLING_BLOW). A tap logs exactly the threshold, so it never overkills.
     */
    private void payOverkill(long userId, BigDecimal amount, List<BigDecimal> completedThresholds,
                             Long activityId, Instant now) {
        boolean overkill = completedThresholds.stream()
                .anyMatch(threshold -> amount.compareTo(threshold.multiply(OVERKILL_FACTOR)) >= 0);
        if (overkill) {
            xpEvents.save(new XpEvent(userId, "AURA", OVERKILL_AURA, "OVERKILL", activityId, now));
        }
    }

    public record LogResult(Activity activity, boolean created) { }
    public record StatMapping(String unit, String statCode, int xpPerUnit) { }

    /**
     * Completes today's open instances this activity matches, and returns the thresholds of the
     * habits it completed (empty if none), so log() can tell an overkill.
     * RETURNING gives exactly the rows this UPDATE changed, in the same statement.
     */
    private List<BigDecimal> completeMatchingHabits(long userId, String activityTypeCode, BigDecimal amount,
                                                    Instant now, LocalDate today) {
        List<BigDecimal> thresholds = jdbc.sql("""
            UPDATE habit_instance i
            SET status = 'DONE', completed_at = :now
            FROM habit h
            WHERE h.id = i.habit_id          
            AND i.user_id = :userId
            AND i.period_start = :today
            AND i.status = 'OPEN'
            AND h.activity_type_code = :typeCode
            AND h.threshold <= :amount
            RETURNING h.threshold 
        """)
        .param("userId", userId)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("today", today)
        .param("typeCode", activityTypeCode)
        .param("amount", amount)
        .query(BigDecimal.class)
        .list();
        return thresholds;
    }

    // The per-day half of story 4: the player's local day, as a half-open range of instants.
    private void checkDayCap(long userId, String activityTypeCode, BigDecimal amount, String unit,
                             LocalDate today, ZoneId zone) {
        // Locks the player's row until the transaction ends, so one player's logs run one at a time.
        jdbc.sql("SELECT id FROM app_user WHERE id = :userId FOR UPDATE")
            .param("userId", userId)
            .query(Long.class)
            .single();
        BigDecimal logged = jdbc.sql("""
            SELECT COALESCE(SUM(amount), 0)
            FROM activity
            WHERE user_id = :userId
            AND activity_type_code = :type
            AND created_at >= :start AND created_at < :end
            """)
            .param("userId", userId)
            .param("type", activityTypeCode)
            .param("start", today.atStartOfDay(zone).toOffsetDateTime())
            .param("end", today.plusDays(1).atStartOfDay(zone).toOffsetDateTime())
            .query(BigDecimal.class)
            .single();
        BigDecimal cap = DAY_CAPS.get(unit);
        if (logged.add(amount).compareTo(cap) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %s %s per day".formatted(cap, unit));
        }
    }

    // Logs an activity and pays its XP. Called by ActivityController and HabitService (the tap)    
    @Transactional
    public LogResult log(long userId, String activityTypeCode, BigDecimal amount,
                        UUID clientRequestId, Long habitInstanceId) {
        var existing = activities.findByUserIdAndClientRequestId(userId, clientRequestId);
        if (existing.isPresent()) {
            return new LogResult(existing.get(), false);
        }

        ZoneId zone = users.findById(userId).orElseThrow().getTimezone();
        LocalDate today = LocalDate.now(clock.withZone(zone));

        List<StatMapping> mapping = jdbc.sql("""
        SELECT t.unit, s.stat_code, s.xp_per_unit
        FROM activity_type t
        JOIN activity_type_stat s ON s.activity_type_code = t.code
        WHERE t.code = :code
        """)
        .param("code", activityTypeCode)
        .query(StatMapping.class)
        .list();
        if (mapping.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown activity type '%s'".formatted(activityTypeCode));
        }
        String unit = mapping.getFirst().unit();
        if (amount.compareTo(CAPS.get(unit)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most %s %s per activity".formatted(CAPS.get(unit), unit));
        }
        checkDayCap(userId, activityTypeCode, amount, unit, today, zone);
        
        Instant now = clock.instant();
        Activity activity = new Activity(userId, activityTypeCode, amount, clientRequestId, now, habitInstanceId);
        Activity saved = activities.saveAndFlush(activity);

        int damage = 0;
        for (StatMapping m : mapping) {
            int xp = amount
                    .multiply(BigDecimal.valueOf(m.xpPerUnit()))
                    .setScale(0, RoundingMode.FLOOR)
                    .intValueExact();
            if (xp > 0) {
                xpEvents.save(
                    new XpEvent(userId, m.statCode(), xp, "ACTIVITY", saved.getId(), now)
                );
                damage += xp;
            }
        }
        List<BigDecimal> completed = completeMatchingHabits(userId, activityTypeCode, amount, now, today);
        payOverkill(userId, amount, completed, saved.getId(), now);
        // Damage is the activity's XP, never its aura. Same transaction: a failed hit rolls the
        // activity back too. A repeated clientRequestId returned at the top, so a retry never hits.
        raids.hitForActivity(userId, saved.getId(), damage, now);
        return new LogResult(saved, true);
    }
}
