# World -> the voice, the rules of the world, its stories and its places

Everything that makes the app a world instead of a themed interface. All names and all text in
the world are the owner's own invention. These files hold the rules for the text, not the text.

This is the folder's catalogue. Status is written here and nowhere else. The labels are
explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [tone.md](tone.md) | How every line is written; the one exception | first | `settled` for rules 1, 4, 9, 10 and 11; `proposed` for the rest | player-facing text is in the seed rows of the migrations; `static/js/copy.js` does not exist yet |
| [world_bible.md](world_bible.md) | The twelve questions whose answers every text must agree with | middle | `proposed`; no question is answered | none |
| [lore.md](lore.md) | How pieces of story reach the player | middle | `proposed` | none |
| [places.md](places.md) | The pages of the app as locations, and when each opens | middle | `proposed`; the place names are the owner's | none |

## Text that already exists

The owner has written, in seed rows:

- the names of the classes; their taglines are still empty (see [classes](../progression/classes.md)),
- the starter habits (see [starter habits](../habits/starter_habits.md)),
- four bosses with taglines, on the branch `day5_guild_raid` (see [raids](../guild/raids.md)).

None of it has been checked against [tone](tone.md) yet. `docs/PLAN.md` puts a tone pass over
all text on the front-end day.
