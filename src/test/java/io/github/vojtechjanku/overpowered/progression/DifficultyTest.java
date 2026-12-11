package io.github.vojtechjanku.overpowered.progression;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class DifficultyTest {

    @Test
    void oneStatGetsAllTheXp() {
        assertThat(Difficulty.EASY.xpFor(Set.of(Stat.CHA))).containsExactly(new StatXp(Stat.CHA, 10));
        assertThat(Difficulty.HARD.xpFor(Set.of(Stat.STR))).containsExactly(new StatXp(Stat.STR, 50));
    }

    @Test
    void theRemainderGoesToTheEarlierStatsInStatOrder() {
        // Ticked in any order, split in the order STR, INT, CHA, DEX, TEN.
        assertThat(Difficulty.MEDIUM.xpFor(List.of(Stat.TEN, Stat.STR)))
                .containsExactly(new StatXp(Stat.STR, 13), new StatXp(Stat.TEN, 12));
        assertThat(Difficulty.HARD.xpFor(Set.of(Stat.DEX, Stat.INT, Stat.CHA)))
                .containsExactly(new StatXp(Stat.INT, 17), new StatXp(Stat.CHA, 17), new StatXp(Stat.DEX, 16));
    }

    @Test
    void tickingMoreStatsNeverPaysMore() {
        for (Difficulty difficulty : Difficulty.values()) {
            int total = difficulty.xpFor(Set.of(Stat.values())).stream().mapToInt(StatXp::amount).sum();
            assertThat(total).isEqualTo(difficulty.xp());
        }
        assertThat(Difficulty.MEDIUM.xpFor(Set.of(Stat.values())))
                .extracting(StatXp::amount)
                .containsExactly(5, 5, 5, 5, 5);
    }
}
