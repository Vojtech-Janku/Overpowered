package io.github.vojtechjanku.overpowered.habit;

import java.util.List;

import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Stat;

/**
 * One of today's habits as the Dungeon shows it. A goal habit also carries its goal, the taps
 * in the current week or month ({@code progress}, 0 for a habit on days), whether that period's
 * goal is already met, and the taps on today's item ({@code tapsToday}; a day ticked counts one).
 */
public record TodayHabit(Long instanceId, Long habitId, String title, Difficulty difficulty, List<Stat> stats,
                         String status, int streak, Goal goal, int progress, boolean goalMet,
                         int tapsToday) { }
