# Stats -> the numbers that say what kind of hero the player is

A stat is one area in which the player grows. Real activities pay XP into stats, and each stat
has its own level (see [levels](levels.md)). One stat, Aura, works differently and has its own
file: [aura](aura.md).

## Rules

1. There are six stats:

   | Code | Name |
   | --- | --- |
   | `STR` | Strength |
   | `VIT` | Vitality |
   | `INT` | Intelligence |
   | `DEX` | Dexterity |
   | `CHA` | Charisma |
   | `AURA` | Aura |

2. Every activity type pays XP into one or more of the first five stats, at a fixed rate per
   unit. The rates are in [activities and XP](activities_and_xp.md).
3. No activity type pays into `AURA`.
4. A player's total in a stat is the sum of their XP events for that stat. No total is stored.
5. A player has every stat from the start, at zero.

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `stat` | `code`, `name` | seed data |

## What each stat stands for in real life

From the owner's first sketch. This is the meaning a new activity type should be judged by.

| Stat | Meaning in the sketch | Fed today by |
| --- | --- | --- |
| Strength | physical strength | running, capoeira, push-ups |
| Vitality | the sketch calls it Constitution and says "not sure what this maps to irl" | running, capoeira |
| Intelligence | the ability to analyse and solve problems | study, reading, explaining how an object works, writing a poem |
| Dexterity | the ability to do refined, precise physical actions | cello, drawing |
| Charisma | social abilities, soft skills | writing a poem |

## History

- The first migration had Agility and Artistry. On 2026-11-23 the migration `V1.1` replaced
  them with Dexterity and Charisma.

## Proposed

From the design draft. The owner has not decided, and the set above is what is built.

- **A set derived from what people really track.** Six stats, one per group of life areas: body
  (all physical training), recovery (sleep, food, rest, reflection), mind (learning and focused
  work), craft (making and performing), bond (time given to other people), discipline (order at
  home, money, attention). The names are placeholders.
- The gap it would close: today nothing pays for sleep, food, chores, money or time with
  friends, and creative work is split over three stats.

## Open

- [?] What does Vitality mean in real life? Today it is paid by the same activities as
  Strength.
- [?] Charisma is paid by one activity only, and that activity is writing a poem alone. Which
  social activities should pay it?
- [?] Is the stat set final? Two stats can be merged later by adding their XP together. One stat
  cannot be split once events are stored, so a change gets more expensive every week.
