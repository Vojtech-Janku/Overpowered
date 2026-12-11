package io.github.vojtechjanku.overpowered.progression;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Plain unit tests: no Spring, no database. They check the rules of the curve, not its exact
 * numbers, so they keep passing when BASE or EXPONENT is tuned.
 */
class LevelCurveTest {

    @Test
    void noXpIsLevelZero() {
        var level = LevelCurve.of(0);

        assertThat(level.level()).isZero();
        assertThat(level.xpIntoLevel()).isZero();
        assertThat(level.xpForNextLevel()).isEqualTo(LevelCurve.totalXpFor(1));
    }

    @Test
    void negativeXpCountsAsZero() {
        // Aura can go below zero; the curve must not produce a negative level or progress.
        assertThat(LevelCurve.of(-500)).isEqualTo(LevelCurve.of(0));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 5, 10, 25, 50})
    void reachingTheThresholdExactlyGivesTheLevel(int n) {
        long threshold = LevelCurve.totalXpFor(n);

        assertThat(LevelCurve.of(threshold - 1).level()).isEqualTo(n - 1);
        assertThat(LevelCurve.of(threshold).level()).isEqualTo(n);
        assertThat(LevelCurve.of(threshold + 1).level()).isEqualTo(n);
    }

    @Test
    void progressIsMeasuredFromTheStartOfTheCurrentLevel() {
        var level = LevelCurve.of(LevelCurve.totalXpFor(3) + 5);

        assertThat(level.level()).isEqualTo(3);
        assertThat(level.xpIntoLevel()).isEqualTo(5);
        assertThat(level.xpForNextLevel()).isEqualTo(LevelCurve.totalXpFor(4) - LevelCurve.totalXpFor(3));
    }

    @Test
    void everyLevelCostsMoreThanTheOneBefore() {
        // The design goal: early levels come easily, later ones take a bit more.
        long previousCost = 0;
        for (int n = 1; n <= 100; n++) {
            long cost = LevelCurve.totalXpFor(n) - LevelCurve.totalXpFor(n - 1);
            assertThat(cost).as("cost of level %d", n).isGreaterThan(previousCost);
            previousCost = cost;
        }
    }

    @Test
    void firstLevelComesWithOneTypicalActivity() {
        // A HARD quest gives 50 XP; level 1 should be within reach of the first day.
        assertThat(LevelCurve.totalXpFor(1)).isBetween(1L, 100L);
    }
}
