# Lore -> pieces of story as a reward

The owner wants rewards to include "bits of storytelling and lore, giving the feeling of a
connected living world". All of the text is the owner's to write, so the amount of writing is a
real cost. This file says how lore reaches the player; it holds none of the lore itself.

## Rules

1. Lore is only ever given for something the player did. It is never bought and never given for
   opening the app.
2. Every piece agrees with [the world's rules](world_bible.md) and follows [tone](tone.md).
3. Lore text lives in seed rows in migrations, like all other player-facing text.

## Proposed

All from the design draft. None of it is built.

| Way of delivering | Text for a start | What triggers it |
| --- | --- | --- |
| Narrator lines on events | about 40 one-liners, several per kind of event | a checked-off habit, a perfect day, a change in Aura |
| Codex fragments of two or three sentences | about 20 | a level, a streak, a first time |
| Boss dossiers: short profiles of raid bosses | 3 pieces per boss | the raid starts, the boss is at half health, the boss falls |
| A chronicle of the week | about 6 templates filled in from real data | the week ends |

- A **codex** is a page where unlocked pieces can be read again. It lives in the place called
  the Archive, a placeholder name (see [places](places.md)).
- Two cheap ways to make the world feel connected: every proper noun appears in at least three
  pieces, and templates take their details from real data (names, numbers, the day of the last
  hit on a boss).
- Left for later: letters from characters, and a shared map that fills in as all players act
  (see `inbox.md`).

## Open

- [?] Which of the four ways come first, and how many pieces can the owner write for a start?
- [?] The four bosses seeded on the branch `day5_guild_raid` have names. Do they get dossiers?
