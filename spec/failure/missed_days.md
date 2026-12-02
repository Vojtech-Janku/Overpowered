# Missed days -> what skipping a day costs

Losing Aura for a skipped day is the stake that replaced penalty quests when the project
pivoted. This file holds the rule as it is built, and the proposals for making it kinder
without making it empty.

## Rules

1. A missed day is a day that had at least one habit instance, of which none was done.
2. When a missed day closes, the player loses Aura. The amount is in
   [aura](../progression/aura.md).
3. A day on which at least one habit was done is not a missed day, however many were left
   undone. It costs nothing.
4. Habits that were not done by the end of the day are marked `FAILED`. A failed instance
   cannot be done later.
5. XP and levels are never taken away. Only Aura is at stake.

## Edge cases

- The loss repeats without end. The daily reset creates instances for every player every day,
  so a player who stops opening the app has a missed day every day and loses Aura every day,
  for as long as they stay away. Aura has no floor, so the total keeps falling below zero.
  This is the first item under `Things to avoid` in
  [methodology](../product/methodology.md).
- A player who switches off all their habits has no instances, and so no missed days. Today
  that is the only way to step away without loss.
- One light habit is enough to make a rest day safe, by rule 3.

## Proposed

From the design draft. None of it is built, and the owner has not decided.

1. **Losses stop after three missed days in a row.** From the fourth day the character is
   dormant: no instances are created and nothing more is lost until the player returns.
2. **Reserve days.** A small number of missed days each week cost nothing and keep the
   player's streaks. They are used automatically, with no setup. The price of using one is that
   the week no longer counts as perfect.
3. **A floor at zero for Aura.** See [aura](../progression/aura.md).
4. **A way to win part of the loss back.** See [monastery](monastery.md).

Why: research on habits says that one missed day does little harm, and that goals with a few
allowed skips are kept longer than rigid ones (rows 3 and 5 in
[methodology](../product/methodology.md)).

## Numbers

Placeholders for the proposals.

| What | Value |
| --- | --- |
| Missed days in a row that cost Aura | 3 |
| Reserve days per week | 1 or 2; any number is a guess |

## Open

- [?] Does a missed day cost Aura at once, as today, or only after the week's reserve days are
  used? This changes how losing Aura feels, so it is the owner's call.
- [?] Is the endless loss during an absence intended? It is the behaviour most likely to stop a
  friend from coming back.
- [?] What does a dormant player look like to the guild?
