package io.github.vojtechjanku.overpowered.guild;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * This week's raid as a guild member sees it: the boss, its HP, every hit so far, the guild's
 * Inspiring Shout while it lasts ({@code buff}, null when none), and its morale today
 * ({@code morale}, null when yesterday left none).
 * {@code bossCode} names the boss's pictures for the page; {@code bossVice} is the vice the boss
 * stands for, null until the spec names it. {@code bossDefeatedText} takes the tagline's place once
 * the boss is beaten, null while nobody has written it.
 */
public record RaidResponse(Long id, LocalDate weekStart, String bossCode, String bossName, String bossTagline,
                           String bossVice, String bossDefeatedText, int maxHp, int hpRemaining, String status,
                           List<Hit> hits, Buff buff, Morale morale) {

    /**
     * One hit on the boss. {@code skillCode} names the skill that landed it, null for a finished
     * habit, quest or mission. {@code title} is what the player finished, on their own hits only:
     * null on a guildmate's, whose doings are private. OffsetDateTime, not Instant: what the
     * Postgres driver reads a timestamptz as.
     */
    public record Hit(String displayName, String skillCode, String title, int damage, boolean killingBlow,
                      OffsetDateTime createdAt) { }

    /** An Inspiring Shout: who shouted, until when it lasts, and how much harder every hit lands. */
    public record Buff(String displayName, OffsetDateTime until, int percent) { }

    /**
     * How many members finished something yesterday, their Charisma levels together, and how much
     * harder every hit lands today for it.
     */
    public record Morale(int members, int charisma, int percent) { }
}
