package io.github.vojtechjanku.overpowered.habit;

import java.math.BigDecimal;

public record TodayHabit(Long instanceId, String title, String activityTypeCode, 
  BigDecimal threshold, String status, int streak) {}