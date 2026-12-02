# Starter habits -> a new player has habits without creating any

Every class comes with a small pack of ready-made habits. A new player presses "Start" on the
pre-ticked pack and has a list for today. This is what makes the first minute possible (see
[pitch](../product/pitch.md)).

## Rules

1. Each class has a starter pack. A pack is seed data: for each habit a title, an optional
   description, an activity type and a threshold.
2. After registering, the player is shown the pack of their class and chooses which habits to
   start. Decided by the owner on 2026-11-27.
3. The chosen habits are copied into the player's own habits. From then on the copies are the
   player's, and nothing links them back to the pack.
4. Choosing creates today's instances at once, so the list is ready the moment the player
   presses the button.
5. Choosing a habit the player already has changes nothing.
6. A player can only choose from the pack of their own class.

## Numbers

Placeholders. The titles and descriptions are the owner's, and live in the migration
`V4__habits.sql`.

| Class | Activity type | Threshold |
| --- | --- | --- |
| Fighter | `PUSHUPS` | 10 reps |
| Fighter | `RUN` | 1 km |
| Sorcerer | `READ_FROM_A_BOOK` | 1 time |
| Sorcerer | `EXPLAIN_HOW_AN_OBJECT_WORKS` | 1 time |
| Bard | `WRITE_A_POEM` | 1 time |
| Bard | `DRAW_SOMETHING` | 1 time |

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `starter_habit` | `class_code`, `title`, `description`, `activity_type_code`, `threshold` | seed data; a class has each title once; only ever copied, never referenced |

## API

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `GET /api/me/starter-habits` | none | the pack of the player's class: `[{title, description, activityTypeCode, threshold}]` | |
| `POST /api/me/starter-habits` | `{titles}` | 200 with all the player's active habits | 400 no titles, or a title that is not in the player's pack |

## Edge cases

- There is no screen for this yet. The front end has to tick the whole pack in advance, so that
  the player only presses "Start".
- Registering does not log the player in, and does not create any habit. A player who registers
  and never picks has an empty list.

## Proposed

From the design draft.

- **One light habit in every pack**, such as stretching, so that a rest day in training is not
  a missed day.
- **Small thresholds on purpose.** A starter habit should be hard to refuse (see row 6 in
  [methodology](../product/methodology.md)). The packs above already follow this.

## Open

- [?] `docs/PLAN.md` asks for three to five habits per class. Each pack has two today.
- [?] The Fighter's pack is two physical habits every day, with no rest day. See
  [weekly habits](weekly_habits.md).
