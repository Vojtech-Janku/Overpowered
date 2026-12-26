package io.github.vojtechjanku.overpowered.progression;

import java.util.List;

/**
 * What one action paid, as the client shows it. {@code damage} is 0 without a guild or an active
 * raid; {@code streakDamage} is the part of it that a habit's streak added, and {@code magical}
 * tells a magic hit from a physical one. {@code xp} is empty when nothing was paid.
 */
public record Reward(List<StatXp> xp, int aura, int gold, int damage, int streakDamage, boolean magical,
                     boolean killingBlow) {

    public static final Reward NOTHING = new Reward(List.of(), 0, 0, 0, 0, false, false);

    public static Reward aura(int aura) {
        return new Reward(List.of(), aura, 0, 0, 0, false, false);
    }

    /** The same reward with more gold in it. */
    public Reward plusGold(int more) {
        return new Reward(xp, aura, gold + more, damage, streakDamage, magical, killingBlow);
    }
}
