package io.github.vojtechjanku.overpowered.habit;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/** The span a goal is counted over: a week (Monday to Sunday) or a calendar month. */
public enum GoalPeriod {
    WEEK, MONTH;

    /** The first day of the period that {@code day} falls in. */
    public LocalDate startOf(LocalDate day) {
        return switch (this) {
            case WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> day.withDayOfMonth(1);
        };
    }
}
