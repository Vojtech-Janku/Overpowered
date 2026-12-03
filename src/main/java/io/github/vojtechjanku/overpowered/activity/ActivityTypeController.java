package io.github.vojtechjanku.overpowered.activity;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The activity types a habit can be built on, for the "new habit" form. Needs a login. */
@RestController
class ActivityTypeController {

    private final JdbcClient jdbc;

    ActivityTypeController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Only types that pay XP in at least one stat: ActivityService rejects a type without a
     * stat mapping, so offering one would create a habit that can never be checked off.
     */
    @GetMapping("/api/activity-types")
    List<ActivityTypeResponse> list() {
        return jdbc.sql("""
                SELECT t.code, t.name, t.unit
                FROM activity_type t
                WHERE EXISTS (SELECT 1 FROM activity_type_stat s WHERE s.activity_type_code = t.code)
                ORDER BY t.name
                """)
                .query(ActivityTypeResponse.class)
                .list();
    }

    record ActivityTypeResponse(String code, String name, String unit) { }
}
