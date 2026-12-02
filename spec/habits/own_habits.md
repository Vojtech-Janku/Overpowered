# Own habits -> a player adds a habit in one form

The starter pack is a beginning. Later a player can add habits of their own, when they feel
like it and never before they are allowed to start.

## Rules

1. A player creates a habit by giving a title, an activity type and a threshold. A description
   is optional.
2. A habit left without a threshold gets 1.
3. A threshold may not be above the day cap of the activity type's unit (see
   [activities and XP](../progression/activities_and_xp.md)).
4. A player cannot have two habits with the same title.
5. A new habit appears on today's list at once.
6. There is no limit on how many habits a player has.

## Numbers

| What | Value |
| --- | --- |
| Longest title | 64 characters |
| Longest description | 256 characters |

## API

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/me/habits` | `{title, description, activityTypeCode, threshold}` | 201 with the habit | 400 blank title, unknown activity type, threshold not positive or over the day cap; 409 a habit with that title exists |

The table for habits is in [daily habits](daily_habits.md).

## Edge cases

- A push-up habit can be created that can never be done. The day cap for reps is 500 and the
  cap for one activity is 100. A habit of 101 to 500 reps is accepted, but its tap is rejected,
  and no single activity can reach it. No test covers this.
- Every habit a player adds is one more habit that must be done for a perfect day (see
  [aura](../progression/aura.md)).

## Open

- [?] Should rule 3 use the cap for one activity instead of the day cap? That would close the
  push-up case.
- [?] Is a limit on the number of habits needed? The day caps already bound the XP. What grows
  without a limit is the list a player must finish for a perfect day.
- [?] `docs/PLAN.md` lists "creating your own habits" among the things to cut if the week runs
  short. It is built. Does the front end still get a form for it in the first stage?
