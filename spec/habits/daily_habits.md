# Daily habits -> today's list, checked off with one tap

A habit is one player's recurring goal, such as "run 2 km every day". Every day it appears on
the player's list once, and one tap checks it off. This is the screen the player sees most, so
the rules here serve rule 2 in [pillars](../product/pillars.md): no setup, almost no upkeep.

## Rules

### What a habit is

1. A habit belongs to one player. It has a title, an optional description, an activity type, a
   threshold, and a switch that says whether it is active.
2. The threshold is the amount, in the unit of the activity type, that counts as doing the habit
   once. It is also the amount that one tap logs.
3. Every habit is daily. Weekly habits are specified in [weekly habits](weekly_habits.md) and
   not built.
4. Habits are rows of their own for each player. There is no shared catalogue that players
   subscribe to. Decided by the owner on 2026-11-24.

### Today's list

5. For each day, an active habit has one instance. The day is the player's own local day (see
   [time](../platform/time.md)).
6. An instance is `OPEN`, `DONE` or `FAILED`.
7. Instances for today are created when the player creates a habit, when they pick starter
   habits, and by the [daily reset](daily_reset.md).

### The tap

8. Tapping an open instance of today logs one activity of the habit's type, with the habit's
   threshold as the amount. The XP comes from that activity, by the rules in
   [activities and XP](../progression/activities_and_xp.md).
9. Checking off a habit pays no XP of its own.
10. Tapping an instance that is already done changes nothing and returns it as it is. A double
    tap is therefore harmless.
11. The caps on activities apply to taps too.

### Checking off by logging

12. Any activity the player logs, tapped or typed, checks off every open instance of today whose
    habit has the same activity type and a threshold at or below the activity's amount.
13. Only that one activity's amount counts. Two runs of 1 km do not check off a habit of 2 km.

### Switching off

14. A player can switch a habit off and on again. A habit that is off gets no new instances.
    Its instance for today stays.

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `habit` | `id`, `user_id`, `title`, `description`, `activity_type_code`, `threshold`, `frequency`, `active`, `created_at` | a player has each title once; `threshold > 0`; `frequency` can only be `DAILY` |
| `habit_instance` | `id`, `habit_id`, `user_id`, `period_start`, `status`, `completed_at` | one instance per habit per day; `completed_at` is set exactly when the status is `DONE` |

## API

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `GET /api/habits` | none | today's instances, by title: `[{instanceId, title, activityTypeCode, threshold, status, streak}]` | |
| `POST /api/habits/{instanceId}/complete` | none | 200 with that instance | 404 not the player's; 409 the instance is `FAILED`, or is not today's; 400 over an activity cap |
| `GET /api/me/habits` | none | all the player's habits, including those switched off | |
| `PATCH /api/me/habits/{id}` | `{active}` | 200 | 404 not the player's; 400 no `active` |

Creating a habit is in [own habits](own_habits.md). The `streak` field is in
[streaks](streaks.md).

## Edge cases

- A tap can check off a second habit. Tapping "run 4 km" while "run 2 km" is open checks off
  both, by rule 12. No test covers this.
- A habit that is switched back on appears on today's list only at the next creation of
  instances: the next run of the daily reset, at most 15 minutes later.
- A typed activity that checks off habits keeps no link to them. Only an activity made by a tap
  records which instance it belongs to.
- The description of a habit is stored and not returned by any endpoint.
- Only the switch can be changed. A habit's title, type and threshold cannot be edited, and a
  habit cannot be deleted.

## Open

- [?] Should a tap be able to check off another habit of the same type?
- [?] Does a player need to edit or delete a habit, or is switching it off enough?
- [?] `GET /api/me/habits` returns the player's own `userId` in every habit. Is that wanted?
