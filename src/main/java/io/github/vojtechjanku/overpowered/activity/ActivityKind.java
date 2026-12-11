package io.github.vojtechjanku.overpowered.activity;

/** What an activity row records (V8). */
public enum ActivityKind {
    /** An activity logged with a type and an amount before V8. History only; nothing writes it now. */
    LOG,
    HABIT,
    QUEST,
    /** Today's mission. */
    MISSION,
    /** A practice in the Monastery: breathing, or staring into a wall. */
    PRACTICE
}
