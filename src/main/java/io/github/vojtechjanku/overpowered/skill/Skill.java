package io.github.vojtechjanku.overpowered.skill;

import java.util.Arrays;
import java.util.Optional;

import io.github.vojtechjanku.overpowered.progression.Stat;

/**
 * The one skill of each class. A damage skill scales with a stat; the Inspiring Shout scales
 * with nothing: it raises the guild's hits instead. The names players see are in copy.js.
 */
public enum Skill {
    DEVASTATING_BLOW("FIGHTER", Stat.STR),
    ASTRAL_BOLT("SORCERER", Stat.INT),
    INSPIRING_SHOUT("BARD", null);

    private final String classCode;
    private final Stat scalingStat;

    Skill(String classCode, Stat scalingStat) {
        this.classCode = classCode;
        this.scalingStat = scalingStat;
    }

    /** The skill of a class; every class has one. */
    public static Skill of(String classCode) {
        return Arrays.stream(values())
                .filter(skill -> skill.classCode.equals(classCode))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No skill for class " + classCode));
    }

    /** The stat its damage grows with; empty for a skill that deals no damage. */
    public Optional<Stat> scalingStat() {
        return Optional.ofNullable(scalingStat);
    }
}
