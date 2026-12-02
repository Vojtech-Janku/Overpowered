# Aura -> a stat nobody can log

Aura is the player's standing. It is earned by style and consistency, lost by skipping a day,
and exists to be compared inside the guild. It is the one number in the app that can fall.

## Rules

1. No request can state Aura. No activity type pays into it and no endpoint grants it. The
   server works it out from what the player did.
2. An Aura event is a row in the XP ledger with the stat `AURA`. The player's Aura is the sum of
   those rows.
3. Aura is paid for these events:

   | Event | When it is written | Condition |
   | --- | --- | --- |
   | Perfect day | when the day closes | the day had at least one habit instance, and all of them are done |
   | Missed day | when the day closes | the day had at least one habit instance, and none of them is done |
   | Overkill | at once | the activity checked off at least one habit whose threshold, doubled, is at or below the activity's amount |

4. A day on which some habits were done and some were not pays nothing and costs nothing.
5. A day with no habit instances pays nothing and costs nothing.
6. Each of the day's events is written at most once per player per day, however often the daily
   reset runs.
7. An overkill is paid once per activity, even if the activity checked off several habits.
8. Aura can go below zero. Nothing stops the total from falling.

## Numbers

Placeholders, the owner's to tune.

| Event | Aura |
| --- | --- |
| Perfect day | +10 |
| Missed day | -5 |
| Overkill | +3 |
| Killing blow on a raid boss (planned, see [raids](../guild/raids.md)) | +20 |

## Data

Aura has no table of its own. See `xp_event` in [activities and XP](activities_and_xp.md). The
day's events carry the day in `period_start`, and a unique index on the player, the source and
the day is what makes rule 6 hold.

## Edge cases

- Only the day that just ended is scored. If the daily reset did not run for more than a day,
  the older days get no Aura event (see [daily reset](../habits/daily_reset.md)).
- A habit that was switched off during the day still has its instance for that day, and that
  instance still counts for the perfect day.
- A tap can pay an overkill. Tapping a habit of 4 km while a habit of 2 km of the same type is
  open checks off both, and 4 is twice 2. No test covers this, and a comment in the code says a
  tap never pays an overkill.
- A player with a single habit has a perfect day every time they do it.

## Proposed

Planned in `docs/PLAN.md` and not built:

- **Streak milestones** at 3, 7, 14 and 30 days. The source `STREAK` is allowed in the ledger
  and never written. The plan notes that it needs a change of key first.

From the design draft; the owner has not decided:

- **A floor at zero.** Negative Aura is a tempting joke, but the joke would be on the player
  (see rule 4 in [tone](../world/tone.md)).
- **A perfect day needs at least three active habits**, so that it cannot be had for one tap.
- **A limit on losses in a row.** See [missed days](../failure/missed_days.md).
- **Aura is never spent.** If items are ever added, they are unlocked by deeds, not bought with
  Aura. See `inbox.md`.

## Open

- [?] Can Aura go below zero? `docs/PLAN.md` lists this as open. Today it can.
- [?] Should a tap be able to pay an overkill, and to check off a second habit?
- [?] Is a perfect day with one habit worth the same as one with five?
- [?] What is Aura inside the world? See question 2 in
  [the world's rules](../world/world_bible.md).
