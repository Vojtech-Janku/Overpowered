package io.github.vojtechjanku.overpowered.habit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** "So many times a week or a month": also the JSON shape of a habit's goal. */
public record Goal(@Min(1) @Max(999) int times, @NotNull GoalPeriod per) { }
