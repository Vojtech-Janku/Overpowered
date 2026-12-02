# Daily reset -> closing yesterday and opening today, in the player's own time zone

A day is the player's local day. When it ends, the app closes it: habits that were not done are
marked, the day is scored for Aura, and the list for the new day is made. This is story 3 of
`docs/PLAN.md`.

## Rules

1. A scheduled job runs every 15 minutes and looks at every player.
2. For each player it works out today and yesterday in the player's own time zone (see
   [time](../platform/time.md)), and then does three things in this order.
3. **Close.** Every instance of the player that is still open and belongs to a day before today
   becomes `FAILED`.
4. **Score.** Yesterday is scored for Aura: a perfect day or a missed day, by the rules in
   [aura](../progression/aura.md).
5. **Open.** An open instance for today is created for every active habit of the player.
6. Running the job twice changes nothing the second time. Closing touches open instances only;
   an Aura event for a day can exist once; an instance for a habit and a day can exist once.
7. A failure for one player is logged, and the job goes on with the next player.
8. The job reads the time from the injected clock, never from the system directly, so that a
   test can set the time.

## Numbers

| What | Value |
| --- | --- |
| How often the job runs | every 15 minutes |

## Edge cases

- A player's day turns at the first run after their local midnight. For up to 15 minutes after
  midnight today's list is empty, and an activity logged in that gap checks off nothing.
- Only yesterday is scored. If the job did not run for more than a day, the older days are
  closed as `FAILED` and get no Aura event.
- The job does not check whether a player's day has changed. It does all three steps for every
  player on every run and relies on rule 6.
- The job runs for every player, including one who has not opened the app for months (see
  [missed days](../failure/missed_days.md)).

## Open

- [?] `docs/PLAN.md` describes an hourly job. The code runs it every 15 minutes. Which one is
  meant?
- [?] The tests with a fixed clock around midnight in two time zones are the proof of story 3.
  They were left as practice (step 10 of `docs/day-3.md`), so nothing on `main` tests this job
  yet.
- [?] Should the job skip players whose day has not changed? With a few friends it does not
  matter; it is the first thing to look at if the job ever gets slow.
