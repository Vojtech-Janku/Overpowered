# Streaks -> how many days in a row a habit has been done

A streak makes consistency visible. An unbroken streak motivates; a broken one can make a
player give up (see row 2 in [methodology](../product/methodology.md)), which is why the way a
streak breaks and mends matters as much as the count.

## Rules

1. Every habit has its own streak.
2. The streak is the number of days in the unbroken run of done instances of that habit that
   ends today or yesterday. If the last done day is older than yesterday, the streak is 0.
3. A habit that is still open today does not break its streak. The streak breaks only when a
   day ends without the habit being done.
4. Streaks are worked out from the habit instances when they are asked for. They are never
   stored.
5. The streak of each habit is shown with today's list.

## API

The `streak` field of each item in `GET /api/habits` and in the status window (see
[daily habits](daily_habits.md)).

## Proposed

Planned in `docs/PLAN.md` and not built:

- **Streak milestones** at 3, 7, 14 and 30 days pay Aura (see
  [aura](../progression/aura.md)).

From the design draft; the owner has not decided:

- **A reserve day keeps the streak.** See [missed days](../failure/missed_days.md).
- **A paused player's streaks are frozen.** See [pause](../failure/pause.md).

## Open

- [?] Which streak pays the milestones: each habit's own, or one streak for the player as a
  whole? Today only streaks per habit exist. A player-wide streak needs a definition: a day
  counts if any habit was done, or only if all were.
- [?] Is the longest streak a habit ever had worth keeping and showing?
