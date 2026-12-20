package io.github.vojtechjanku.overpowered.habit;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import io.github.vojtechjanku.overpowered.progression.Rewards;

/** What a goal habit pays: Aura, once per period, on the tick that reaches the goal. */
@Component
public class HabitGoals {

    private final JdbcClient jdbc;

    public HabitGoals(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Called under the player's lock, after the day turned DONE. Counts the habit's taps in the
     * period {@code day} falls in (a day ticked without a tap counts once); if they reach the goal,
     * records the period as met and pays.
     * The primary key of {@code habit_goal_met} lets only one tick record a period, so a later tick
     * (or a retry) inserts nothing and pays nothing. The Aura event names the tick's activity and
     * has no period_start, so two goal habits met in the same week do not clash on the Aura-per-period
     * index. It runs whether or not the tick itself paid XP: the daily pay limit does not cover it.
     */
    public void payIfMet(long userId, Habit habit, LocalDate day, long activityId, Instant now) {
        Goal goal = habit.getGoal();
        LocalDate start = goal.per().startOf(day);
        int done = jdbc.sql("""
                SELECT COUNT(*) FROM activity a JOIN habit_instance i ON i.id = a.habit_instance_id
                WHERE i.habit_id = :habitId AND i.status = 'DONE'
                  AND i.period_start >= :start AND i.period_start <= :day
                """)
                .param("habitId", habit.getId())
                .param("start", start)
                .param("day", day)
                .query(Integer.class)
                .single();
        if (done < goal.times()) {
            return;
        }
        int recorded = jdbc.sql("""
                INSERT INTO habit_goal_met (habit_id, per, period_start, activity_id)
                VALUES (:habitId, :per, :start, :activityId)
                ON CONFLICT DO NOTHING
                """)
                .param("habitId", habit.getId())
                .param("per", goal.per().name())
                .param("start", start)
                .param("activityId", activityId)
                .update();
        if (recorded == 1) {
            jdbc.sql("""
                    INSERT INTO xp_event (user_id, stat, amount, source, activity_id, created_at)
                    VALUES (:userId, 'AURA', :amount, 'HABIT_GOAL', :activityId, :now)
                    """)
                    .param("userId", userId)
                    .param("amount", Rewards.HABIT_GOAL_AURA)
                    .param("activityId", activityId)
                    .param("now", now.atOffset(ZoneOffset.UTC))
                    .update();
        }
    }
}
