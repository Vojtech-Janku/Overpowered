package io.github.vojtechjanku.overpowered.guild;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * This week's raid as a guild member sees it: the boss, its HP and every hit so far.
 * {@code bossCode} names the boss's pictures for the page; {@code bossVice} is the vice the boss
 * stands for, null until the spec names it.
 */
public record RaidResponse(Long id, LocalDate weekStart, String bossCode, String bossName, String bossTagline,
                           String bossVice, int maxHp, int hpRemaining, String status, List<Hit> hits) {

    /**
     * One hit on the boss. {@code skillCode} names the skill that landed it, null for a finished
     * habit or quest. OffsetDateTime, not Instant: what the Postgres driver reads a timestamptz as.
     */
    public record Hit(String displayName, String skillCode, int damage, boolean killingBlow,
                      OffsetDateTime createdAt) { }
}
