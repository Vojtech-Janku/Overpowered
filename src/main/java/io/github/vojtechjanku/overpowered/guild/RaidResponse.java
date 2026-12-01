package io.github.vojtechjanku.overpowered.guild;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** This week's raid as a guild member sees it: the boss, its HP and every hit so far. */
public record RaidResponse(Long id, LocalDate weekStart, String bossName, String bossTagline,
                           int maxHp, int hpRemaining, String status, List<Hit> hits) {

    /** One hit on the boss. OffsetDateTime, not Instant: what the Postgres driver reads a timestamptz as. */
    public record Hit(String displayName, int damage, boolean killingBlow, OffsetDateTime createdAt) { }
}
