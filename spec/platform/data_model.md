# Data model -> an index of the tables

This file only says which feature file owns each table. The columns and the rules of a table
are written in the owning file, under `Data`, and nowhere else. The migrations are the final
word on types and constraints.

## Rules

1. Flyway owns the schema. Hibernate only validates it and never changes it.
2. Every schema change is a new migration. A migration that has been merged to `main` is never
   edited.
3. Totals are never stored. Levels, Aura and streaks are worked out from the rows when they are
   asked for.
4. Seed data (stats, activity types, classes, starter packs, bosses) lives in migrations and is
   never changed by the app.

## Tables

| Table | Kind | Migration | Owned by |
| --- | --- | --- | --- |
| `app_user` | players | `V1`, `V2` | [accounts](accounts.md) |
| `stat` | seed | `V1`, `V1.1`, `V2` | [stats](../progression/stats.md) |
| `activity_type` | seed | `V1`, `V1.1`, `V4` | [activities and XP](../progression/activities_and_xp.md) |
| `activity_type_stat` | seed | `V1`, `V1.1`, `V4` | [activities and XP](../progression/activities_and_xp.md) |
| `player_class` | seed | `V2`, `V4` | [classes](../progression/classes.md) |
| `activity` | what players did | `V3`, `V4` | [activities and XP](../progression/activities_and_xp.md) |
| `xp_event` | the ledger | `V3`, `V4`, `V5` | [activities and XP](../progression/activities_and_xp.md); the Aura rows in [aura](../progression/aura.md) |
| `starter_habit` | seed | `V4` | [starter habits](../habits/starter_habits.md) |
| `habit` | players' habits | `V4` | [daily habits](../habits/daily_habits.md) |
| `habit_instance` | one habit on one day | `V4` | [daily habits](../habits/daily_habits.md) |
| `guild` | guilds | `V5` | [guilds](../guild/guilds.md) |
| `guild_member` | who is in which guild | `V5` | [guilds](../guild/guilds.md) |
| `boss` | seed | `V5`, `V5.1` | [raids](../guild/raids.md) |
| `raid` | one guild's boss for one week | `V5` | [raids](../guild/raids.md) |
| `raid_hit` | one activity's hit on one raid | `V5` | [raids](../guild/raids.md) |

`V5` and `V5.1` exist only on the branch `day5_guild_raid`. Until that branch is merged they may
still change.

## Edge cases

- `V5` widens the rule "an activity can pay each stat once" to "once per source", so that one
  activity can pay Aura both for an overkill and for a killing blow.
