package io.github.vojtechjanku.overpowered.progression;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** How hard a habit or a quest is. It decides the XP and the gold; the numbers are in {@link Rewards}. */
public enum Difficulty {
    EASY, MEDIUM, HARD;

    public int xp() {
        return switch (this) {
            case EASY -> Rewards.XP_EASY;
            case MEDIUM -> Rewards.XP_MEDIUM;
            case HARD -> Rewards.XP_HARD;
        };
    }

    public int gold() {
        return switch (this) {
            case EASY -> Rewards.GOLD_EASY;
            case MEDIUM -> Rewards.GOLD_MEDIUM;
            case HARD -> Rewards.GOLD_HARD;
        };
    }

    /** The gold it takes to turn a quest of this difficulty into a wager. */
    public int wagerStake() {
        return Rewards.WAGER_STAKE_TIMES * gold();
    }

    /** The Aura for winning a wager of this difficulty. */
    public int wagerAura() {
        return switch (this) {
            case EASY -> Rewards.WAGER_AURA_EASY;
            case MEDIUM -> Rewards.WAGER_AURA_MEDIUM;
            case HARD -> Rewards.WAGER_AURA_HARD;
        };
    }

    /**
     * This difficulty's XP split evenly across the stats. What does not divide evenly goes one
     * point at a time to the earlier stats, so MEDIUM over STR and TEN is 13 + 12. The total is
     * the same however many stats are ticked: ticking more never pays more.
     */
    public List<StatXp> xpFor(Collection<Stat> stats) {
        List<Stat> ordered = stats.stream().sorted().toList();
        int share = xp() / ordered.size();
        int remainder = xp() % ordered.size();
        List<StatXp> result = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            int amount = share + (i < remainder ? 1 : 0);
            // Only if XP were tuned below the number of stats; a zero row would break the ledger's CHECK.
            if (amount > 0) {
                result.add(new StatXp(ordered.get(i), amount));
            }
        }
        return result;
    }
}
