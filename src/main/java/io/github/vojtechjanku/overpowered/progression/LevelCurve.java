package io.github.vojtechjanku.overpowered.progression;

public final class LevelCurve {

    private static final long BASE = 60;
    private static final double EXPONENT = 1.5;

    private LevelCurve() {}

    /** Total XP needed to reach this level. */
    static long totalXpFor(int level) {
        return Math.round(BASE * Math.pow(level, EXPONENT));
    }

    public record Level(int level, long xpIntoLevel, long xpForNextLevel) { }

    public static Level of(long totalXp) { 
        int level = 0;
        if (totalXp < 0) totalXp = 0;
        while (totalXpFor(level + 1) <= totalXp) {
            level++;
        }
        long start = totalXpFor(level);
        return new Level(level, totalXp - start, totalXpFor(level + 1) - start);
    }
 
}
