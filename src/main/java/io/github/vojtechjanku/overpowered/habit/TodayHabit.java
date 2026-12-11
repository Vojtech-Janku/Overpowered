package io.github.vojtechjanku.overpowered.habit;

import java.util.List;

import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Stat;

/** One of today's habits as the Dungeon shows it. */
public record TodayHabit(Long instanceId, Long habitId, String title, Difficulty difficulty, List<Stat> stats,
                         String status, int streak) { }
