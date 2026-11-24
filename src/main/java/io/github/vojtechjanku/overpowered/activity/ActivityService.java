package io.github.vojtechjanku.overpowered.activity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityController.ActivityRequest;

@Service 
public class ActivityService {

     // fields: ActivityRepository, XpEventRepository, JdbcClient, Clock (constructor-injected)

    private final ActivityRepository activities;
    private final XpEventRepository xpEvents;
    private final JdbcClient jdbc;
    private final Clock clock;
    private static final Map<String, BigDecimal> CAPS = Map.of(
        "km", new BigDecimal("500"),
        "min", new BigDecimal("600"),
        "reps", new BigDecimal("100"),
        "times", new BigDecimal("1000"));

    public ActivityService(ActivityRepository activities, XpEventRepository xpEvents, 
                            JdbcClient jdbc, Clock clock) {
        this.activities = activities;
        this.xpEvents = xpEvents;
        this.jdbc =jdbc;
        this.clock = clock;
    }

    public record LogResult(Activity activity, boolean created) { }
    public record StatMapping(String unit, String statCode, int xpPerUnit) { }

    @Transactional
    public LogResult log(long userId, ActivityRequest request) {
        var existing = activities.findByUserIdAndClientRequestId(userId, request.clientRequestId());
        if (existing.isPresent()) {
            return new LogResult(existing.get(), false);
        }

        List<StatMapping> mapping = jdbc.sql("""
        SELECT t.unit, s.stat_code, s.xp_per_unit
        FROM activity_type t
        JOIN activity_type_stat s ON s.activity_type_code = t.code
        WHERE t.code = :code
        """)
        .param("code", request.activityTypeCode())
        .query(StatMapping.class)
        .list();
        if (mapping.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown activity type '%s'".formatted(request.activityTypeCode()));
        }
        String unit = mapping.getFirst().unit();
        if (request.amount().compareTo(CAPS.get(unit)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most %s %s per activity".formatted(CAPS.get(unit), unit));
        }
        
        Instant now = clock.instant();
        Activity activity = new Activity(userId, request.activityTypeCode(), request.amount(),
                                            request.clientRequestId(), now);
        Activity saved = activities.saveAndFlush(activity);

        for (StatMapping m : mapping) {
            int xp = request.amount()
                    .multiply(BigDecimal.valueOf(m.xpPerUnit()))
                    .setScale(0, RoundingMode.FLOOR)
                    .intValueExact();
            if (xp > 0) {
                xpEvents.save(
                    new XpEvent(userId, m.statCode(), xp, "ACTIVITY", saved.getId(), now)
                );
            }
        }
        return new LogResult(saved, true);
    }
}
