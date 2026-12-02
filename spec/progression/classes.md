# Classes -> a starter pack and a flavour, never a restriction

A class is the first choice a player makes. It decides which starter habits they are offered,
and later how their character looks. It does not decide what they may do: a Fighter can log
study, and a Bard can run.

## Rules

1. A player picks exactly one class when they register. The choice is required.
2. There are three classes. Their names are the owner's.

   | Code | Name |
   | --- | --- |
   | `FIGHTER` | Fighter |
   | `SORCERER` | Sorcerer |
   | `BARD` | Bard |

3. A class decides which starter habits the player is offered (see
   [starter habits](../habits/starter_habits.md)).
4. A class restricts nothing. Every player can log every activity type and create any habit.
5. A player cannot change class. No endpoint does it.

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `player_class` | `code`, `name`, `tagline` | seed data; `tagline` is empty for all three |
| `app_user` | `class_code` | required; must be a row of `player_class` |

## API

| Endpoint | Returns |
| --- | --- |
| `GET /api/classes` | `[{code, name}]`; open to everyone, because the register page needs it |

## What each class stands for

From the owner's first sketch. These are the owner's own words and the natural source for the
taglines.

| Class | Vibe | Theme |
| --- | --- | --- |
| Fighter | master of the physical | steel your body and soul, overcome any obstacle, shape the world with your own hands |
| Sorcerer | master of magic as a force of nature | understand the invisible fabric of magic, learn to bend the world to your will |
| Bard | master of creation | create the world you want to see, piece by piece; bring your imagination to life |

## Proposed

From the design draft. The owner has not decided.

- **A test for a new class.** Can four daily starter habits be written for it that no other
  class has? If the player would do the same things as in another class, it is a costume, not a
  class.
- **More classes, and other ways to mix them.** See `inbox.md`.

## Open

- [?] The taglines. The column exists and is empty, and the register page does not show it.
- [?] Can a player change class later, and what happens to their habits? `docs/PLAN.md` lists
  this as open.
- [?] Is three the final number for the first stage?
