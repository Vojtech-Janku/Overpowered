# Raids -> the guild fights one boss per week with real activities

Every guild has one raid per week: a boss with a fixed amount of health. Members wear it down by
doing real things. The raid is the reason to act on a day when a player's own habits are not
enough of a reason, and it is story 2 of `docs/PLAN.md` (atomic damage).

Only part of this is built. Rules 1 to 6 are built on the branch. Rules 7 to 13 are planned in
`docs/day-5.md` and not built.

## Rules

### The raid of the week (built)

1. A guild has at most one raid per week.
2. A week starts on Monday at 00:00 UTC for every guild. Members' own time zones are ignored, so
   that the whole guild shares one moment of reset.
3. The raid is created the first time any member asks for the guild's raid in that week. No
   scheduled job creates it.
4. The boss is chosen by rotation through the boss pool, in the order of the boss codes. Every
   guild meets the same boss in the same week.
5. The boss's health is its health per member times the number of members at the moment the
   raid is created. It does not change when members join or leave during the week.
6. Only members of a guild can see its raid.

### Hits (planned)

7. Every activity a member logs is one hit on the guild's raid of the week.
8. The damage of a hit is the XP that the activity paid, summed over its stats. Aura is never
   damage.
9. The damage is taken off the boss in one SQL statement, so that hits arriving at the same
   moment never lose each other's damage:
   `UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :dmg, 0) WHERE id = :id AND hp_remaining > 0 RETURNING hp_remaining`
10. The one hit that takes the boss to zero is the killing blow. There is exactly one per raid.
    It pays Aura to the member who landed it (see [aura](../progression/aura.md)).
11. The same activity can never hit the same raid twice.

### The end of the week (planned)

12. A raid whose boss reaches zero health is `DEFEATED`.
13. A weekly job closes the raids of past weeks whose boss is still alive. They become
    `ESCAPED`. Nothing is taken from anyone when a boss escapes.

## Numbers

Placeholders, tuned by playing. The names and taglines of the bosses are the owner's, and live
in the migration `V5.1__bosses.sql`.

| Boss code | Health per member |
| --- | --- |
| `SHAMBLER` | 500 |
| `FLAGELLANT_SAINT` | 650 |
| `OBSCOURGE` | 900 |
| `TWEAKER` | 1000 |

| What | Value |
| --- | --- |
| The date the rotation is counted from | 2026-11-30 |

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `boss` | `code`, `name`, `tagline`, `hp_per_member` | seed data, never changed by the app |
| `raid` | `id`, `guild_id`, `week_start`, `boss_code`, `max_hp`, `hp_remaining`, `status` | one per guild per week; `0 <= hp_remaining <= max_hp`; `status` is `ACTIVE`, `DEFEATED` or `ESCAPED`; `DEFEATED` exactly when `hp_remaining = 0` |
| `raid_hit` | `id`, `raid_id`, `activity_id`, `user_id`, `damage`, `killing_blow`, `created_at` | one hit per activity per raid; at most one killing blow per raid, enforced by a unique index |

## API

| Endpoint | Success | Errors |
| --- | --- | --- |
| `GET /api/guilds/{guildId}/raid` | 200 with `{id, weekStart, bossName, bossTagline, maxHp, hpRemaining, status, hits}`; each hit is `{displayName, damage, killingBlow, createdAt}` | 404 if the caller is not a member of that guild |

## Edge cases

- Two members asking for the raid at the same moment in a new week get the same raid; the
  second insert does nothing.
- A week in which no member asks for the raid has no raid row. Rule 7 will need the raid to
  exist when the first hit of the week arrives.
- Adding a boss to the pool changes which boss every future week gets, because the rotation
  counts the bosses.

## Proposed

From the design draft. The owner has not decided.

- **Damage per habit instead of damage per XP.** Every checked-off habit deals the same damage,
  whatever its size, so a busy member with two small habits matters as much as a member with
  much free time.
- **Aura for everyone who hit a defeated boss**, not only for the killing blow, so that waiting
  to land the last hit gains little. `docs/day-5.md` recommends against this for the first
  stage.
- **A player without a guild** fights alone: a boss sized for one member.

## Open

- [?] Damage: the XP paid (planned), or one fixed amount per habit (proposed)?
- [?] Is a week in UTC right for a group that lives in one time zone? The other choice in
  `docs/day-5.md` is a guild time zone taken from its creator.
- [?] The four bosses are sized between 500 and 1000 health per member. Can a guild of three win
  in a week at those numbers? Only playing will tell.
