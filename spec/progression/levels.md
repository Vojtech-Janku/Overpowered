# Levels -> XP in a stat, read as a level

A level turns a growing pile of XP into a number that means something. Early levels come
quickly, so that a new player feels strong at once. Later levels cost more.

## Rules

1. Every stat has its own level. There is no overall character level.
2. The total XP needed to reach a level is `60 × level^1.5`, rounded to the nearest whole
   number.
3. A player's level in a stat is the highest level whose total they have reached. With no XP the
   level is 0.
4. Levels are worked out when they are asked for. They are never stored.
5. Levels never go down, because XP never goes down (see
   [activities and XP](activities_and_xp.md)).
6. Aura is read on the same curve. A negative Aura total counts as 0 for the level.

## Numbers

Placeholders, tuned by playing.

| Level | Total XP needed | With 30 XP per session, that is about |
| --- | --- | --- |
| 1 | 60 | 2 sessions |
| 2 | 170 | 6 sessions |
| 3 | 312 | 11 sessions |
| 4 | 480 | 16 sessions |
| 5 | 671 | 23 sessions |
| 10 | 1,897 | 64 sessions |

Two worked examples:

- 120 XP is level 1, with 60 XP into the level.
- 500 XP is level 4, with 20 XP into the level, because 480 is reached and 671 is not.

## API

Levels are returned by the status window (see [frontend](../platform/frontend.md)). For each
stat it gives `{code, totalXp, level, xpIntoLevel, xpForNextLevel}`.

## Edge cases

- `xpForNextLevel` is the total at which the next level starts. It is not the XP still missing.
  The XP still missing is `xpForNextLevel - totalXp`.

## Proposed

- **An overall character level** (design draft): all of a player's XP together, on the same
  curve. See `inbox.md`.
- **A faster first level** (design draft). The pitch promises a player who is "overpowered from
  the first minute". Today the first tap of a starter habit pays between 5 and 15 XP in total,
  and level 1 in a stat needs 60.

## Open

- [?] How many taps should the first level take? With today's starter packs a Fighter who runs
  1 km earns 10 Vitality and 5 Strength, so the first level is several days away.
