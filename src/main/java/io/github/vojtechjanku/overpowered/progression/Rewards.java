package io.github.vojtechjanku.overpowered.progression;

/**
 * Every reward number and limit of the game, in one file, so the game is tuned here and nowhere
 * else. All of them are placeholders until playing says otherwise.
 */
public final class Rewards {

    private Rewards() { }

    // --- Habits and quests ---------------------------------------------------------------------

    /** XP of an EASY habit or quest, split evenly across the stats it trains. */
    public static final int XP_EASY = 10;
    /** XP of a MEDIUM habit or quest, split evenly across the stats it trains. */
    public static final int XP_MEDIUM = 25;
    /** XP of a HARD habit or quest, split evenly across the stats it trains. */
    public static final int XP_HARD = 50;

    /** Gold dropped by an EASY habit or quest, before the Dexterity bonus. */
    public static final int GOLD_EASY = 5;
    /** Gold dropped by a MEDIUM habit or quest, before the Dexterity bonus. */
    public static final int GOLD_MEDIUM = 10;
    /** Gold dropped by a HARD habit or quest, before the Dexterity bonus. */
    public static final int GOLD_HARD = 20;
    /** Every drop of gold gets one more coin per this many Dexterity levels (integer division). */
    public static final int DEX_LEVELS_PER_BONUS_GOLD = 2;

    /** Quests that pay per player's day; later ones still complete, but pay nothing and do not hit. */
    public static final int PAID_QUESTS_PER_DAY = 10;
    /**
     * Habits that pay per player's day; later ones still complete, but pay nothing and do not
     * hit. Without it, switching a habit off and creating a new one would add a paid habit to
     * today's list again and again.
     */
    public static final int PAID_HABITS_PER_DAY = 10;
    /** Most habits a player can have switched on at once. */
    public static final int MAX_ACTIVE_HABITS = 10;
    /** Most quests a player can have open at once, those in questlines included and dormant ones not. */
    public static final int MAX_OPEN_QUESTS = 30;

    // --- Questlines ---------------------------------------------------------------------------

    /**
     * Aura for a finished questline, on time or answered "I made it" after its deadline, however
     * many in a day. Only one finished on a later day than it started pays: a goal of one quest,
     * started and finished at once, would be Aura on demand.
     */
    public static final int QUESTLINE_AURA = 10;
    /** Aura for a questline that failed: answered "I didn't", or left unanswered too long. */
    public static final int QUESTLINE_FAILED_AURA = -10;
    /** Days after the deadline to answer whether you made it; on the day after, it fails on its own. */
    public static final int QUESTLINE_ANSWER_DAYS = 7;
    /** The furthest deadline, in days from today. */
    public static final int QUESTLINE_MAX_DAYS_AHEAD = 365;
    /** Most questlines a player can have open at once. */
    public static final int MAX_OPEN_QUESTLINES = 5;

    // --- Wagers -------------------------------------------------------------------------------

    /** The stake on a wager, as a multiple of the gold its quest pays: a harder one is a bigger prize. */
    public static final int WAGER_STAKE_TIMES = 2;
    /** Days a wager stands before the guild; after them nobody can win it. */
    public static final int WAGER_DAYS = 7;
    /** What comes back of the stake when nobody won it, in percent: a wager always costs something. */
    public static final int WAGER_BACK_PERCENT = 50;
    /** Most wagers of one player that can be open at once. */
    public static final int MAX_OPEN_WAGERS = 3;
    /** Aura for winning an EASY wager, on top of the stake and what the quest pays. */
    public static final int WAGER_AURA_EASY = 2;
    /** Aura for winning a MEDIUM wager. */
    public static final int WAGER_AURA_MEDIUM = 4;
    /** Aura for winning a HARD wager. */
    public static final int WAGER_AURA_HARD = 6;
    /** Won wagers that pay Aura per player's day, so that friends can't trade them for Aura. */
    public static final int PAID_WAGERS_PER_DAY = 3;

    // --- Today's mission and the Monastery ----------------------------------------------------

    /** XP of today's mission, all of it to the mission's stat. */
    public static final int MISSION_XP = 15;
    /** Aura of today's mission. */
    public static final int MISSION_AURA = 3;
    /** Gold dropped by today's mission, before the Dexterity bonus. */
    public static final int MISSION_GOLD = 5;

    /** Aura of the first practice (breathing, staring into a wall) of the player's day; later ones pay nothing. */
    public static final int PRACTICE_AURA = 1;

    /** What the reflection written after a fall returns of the Aura that fall took, in percent, once per fall. */
    public static final int REFLECTION_BACK_PERCENT = 50;
    /** Days after the last missed day of a fall in which it can still be atoned for with a reflection. */
    public static final int ATONEMENT_WINDOW_DAYS = 7;

    // --- Aura from the day, the raid and the Aura Farm ----------------------------------------

    /** Aura for a day on which every habit was done. */
    public static final int PERFECT_DAY_AURA = 10;
    /** Aura for meeting a habit's goal of so many times a week or month, once per habit per period. */
    public static final int HABIT_GOAL_AURA = 10;
    /**
     * What a day on which no habit was done costs, in percent of the player's Aura: a fall. Missed
     * days in a row are one fall.
     */
    public static final int FALL_PERCENT = 10;
    /** Aura for a beaten boss, the same for every guildmate who landed a hit on it. */
    public static final int BOSS_DEFEATED_AURA = 20;

    /** Aura of a flex, for the first PAID_FLEXES_PER_DAY flexes of the player's day. */
    public static final int FLEX_AURA = 2;
    /** Flexes that pay Aura per player's day; later ones are posted but pay nothing. */
    public static final int PAID_FLEXES_PER_DAY = 3;
    /** Aura for a flex's author per kudos from a guildmate, only on a flex that earned Aura itself. */
    public static final int KUDOS_AURA = 1;

    // --- Hits on the boss and class skills ---------------------------------------------------------------------------

    /**
     * A habit hits for one more damage for each time in its streak, up to this much for a player
     * without Tenacity.
     */
    public static final int STREAK_DAMAGE_LIMIT = 5;
    /** How much more a streak can add for each Tenacity level. */
    public static final int STREAK_DAMAGE_PER_TEN_LEVEL = 2;

    /** Damage of a Devastating Blow or an Astral Bolt at level 0 of its stat. */
    public static final int SKILL_BASE_DAMAGE = 20;
    /** Extra damage per level of the skill's stat: STR for the Blow, INT for the Bolt. */
    public static final int SKILL_DAMAGE_PER_LEVEL = 10;
    /** How much harder every hit in the guild lands while an Inspiring Shout lasts, in percent. */
    public static final int SHOUT_BONUS_PERCENT = 25;
    /** How long an Inspiring Shout lasts. A second shout starts it again; shouts don't stack. */
    public static final int SHOUT_HOURS = 24;

    /**
     * Morale: the Charisma levels of everyone who finished something yesterday, times how many they
     * were, and for each this many of that, every hit in the guild lands 1% harder today. So one
     * Charisma level is half a percent for each person who was there.
     */
    public static final int MORALE_CHA_PER_PERCENT = 2;
    /** The most that morale adds, in percent, however big the guild. */
    public static final int MORALE_LIMIT_PERCENT = 50;

    // --- The Agora (the market) -------------------------------------------------------------------

    /** The player's day on which the Agora (the market) opens; the day of registering is day 1. */
    public static final int MARKET_OPENS_ON_DAY = 3;

    // --- The petrification chamber ---------------------------------------------------------------

    /** How far ahead the last day in stone can be. */
    public static final int PETRIFICATION_MAX_DAYS_AHEAD = 14;
    /** Days a player must be awake before turning to stone again. */
    public static final int PETRIFICATION_DAYS_AWAKE = 7;

    // --- The parts, worked out: always rounded up ------------------------------------------------

    /** The Aura a fall takes from a player who has this much. Without any there is nothing to lose. */
    public static int auraLostInAFall(long aura) {
        return Math.toIntExact(Math.ceilDiv(Math.max(aura, 0) * FALL_PERCENT, 100));
    }

    /** The Aura a reflection returns after a fall that took this much. */
    public static int auraBackAfterAFall(int lost) {
        return Math.ceilDiv(lost * REFLECTION_BACK_PERCENT, 100);
    }
}
