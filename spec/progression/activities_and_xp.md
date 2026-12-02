# Activities and XP -> what the player did, and what it earned

An activity is a record of something the player did, in real-world units: "ran 5.3 km". It is
the only evidence the app has. XP is what the server works out from an activity. The player
never states XP; they state what they did.

## Rules

1. An activity has a type and an amount. The amount is in the unit of the type.
2. Activity types are seed data. Each has one unit: `km`, `min`, `reps` or `times`.
3. For every stat the type pays into, the XP is the amount times the type's XP per unit, rounded
   down. If that is zero, nothing is written for that stat.
4. Every XP gain is one row in the XP ledger, `xp_event`. Rows are only ever added.
5. XP never goes down. Only Aura rows may be negative (see [aura](aura.md)).
6. Totals and levels are worked out from the ledger when they are asked for. Nothing is stored
   twice.
7. An activity is accepted only within the caps below. An activity over a cap is rejected whole;
   nothing is stored and nothing is cut down to fit.
8. The day cap counts the player's activities of the same type on the player's own local day
   (see [time](../platform/time.md)).
9. Logging an activity also checks off the habits it matches (see
   [daily habits](../habits/daily_habits.md)) and may pay Aura for an overkill (see
   [aura](aura.md)).
10. The same submission sent twice is stored once (see
    [server authority](../platform/server_authority.md)).

## Numbers

Placeholders, tuned by playing. The names of the types are the owner's.

| Type | Unit | XP per unit |
| --- | --- | --- |
| `RUN` | km | Vitality 10, Strength 5 |
| `CAPOEIRA` | min | Vitality 1, Strength 1 |
| `CELLO` | min | Dexterity 1 |
| `STUDY` | min | Intelligence 1 |
| `PUSHUPS` | reps | Strength 1 |
| `READ_FROM_A_BOOK` | times | Intelligence 5 |
| `EXPLAIN_HOW_AN_OBJECT_WORKS` | times | Intelligence 5 |
| `WRITE_A_POEM` | times | Intelligence 10, Charisma 5 |
| `DRAW_SOMETHING` | times | Dexterity 10 |

| Unit | Most per activity | Most per day, per type |
| --- | --- | --- |
| km | 500 | 50 |
| min | 600 | 480 |
| reps | 100 | 500 |
| times | 1000 | 5 |

Both caps include the number itself: exactly 50 km in a day is allowed.

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `activity_type` | `code`, `name`, `unit` | seed data; `unit` is one of the four |
| `activity_type_stat` | `activity_type_code`, `stat_code`, `xp_per_unit` | seed data; `xp_per_unit > 0` |
| `activity` | `id`, `user_id`, `activity_type_code`, `amount`, `client_request_id`, `created_at`, `habit_instance_id` | `amount > 0`; one row per player and `client_request_id`; `habit_instance_id` is set only when a tap made the activity |
| `xp_event` | `id`, `user_id`, `stat`, `amount`, `source`, `activity_id`, `period_start`, `created_at` | `amount > 0` unless the stat is `AURA`; `source` is a fixed code; one row per activity and stat; a row has an activity or a period |

The sources of an XP event today are `ACTIVITY`, `PERFECT_DAY`, `MISSED_DAY`, `STREAK` and
`OVERKILL`. The branch `day5_guild_raid` adds `KILLING_BLOW`.

## API

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/activities` | `{activityTypeCode, amount, clientRequestId}` | 201 with `{id, activityTypeCode, amount, createdAt}`; 200 with the first activity if the same `clientRequestId` was sent before | 400 unknown type, amount not positive, over a cap |
| `GET /api/activities` | none | the player's own activities, newest first | |

## Edge cases

- For km, minutes and times the cap per activity is above the cap per day, so the day cap is
  always the one that stops the player. For reps it is the other way round.
- An activity that earns zero XP in every stat is still stored.
- An activity cannot be edited, deleted or given an earlier date.
- No endpoint lists the activity types, although every request needs a type code.

## Open

- [?] The front end will need the list of activity types with their units. Which endpoint
  gives it?
- [?] A cap of 5 per day for the `times` unit is shared by every habit of that type. Is that the
  intention for "read from a book"?
- [?] Should a player be able to delete a mistaken activity? Today the ledger cannot be
  corrected.
