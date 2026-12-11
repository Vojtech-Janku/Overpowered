package io.github.vojtechjanku.overpowered.progression;

/**
 * The five stats a player trains, declared in {@code stat.position} order (V7), so sorting by
 * the enum sorts the way every screen lists them. Aura is not here: it is standing, not trained,
 * and no habit or quest can tick it.
 */
public enum Stat {
    STR, INT, CHA, DEX, TEN
}
