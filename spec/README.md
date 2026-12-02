# Overpowered spec -> what the app does, one fact in one place

Started 2026-12-02 as an experiment. The spec says **what** the app does and why.
`docs/PLAN.md` says what gets built **when**. The `docs/day-N.md` and walkthrough files say
**how** it was built.

For the whole app on one page, read [overview.md](overview.md). To work on one feature, read
this file first, then the `README.md` of the folder you need, and from there the one feature
file. You should never need to read the whole spec.

## Layout

```
spec/
  README.md        this file: layout, routing, conventions
  overview.md      the whole app on one page: every feature, how it works and why
  decisions.md     what the owner has settled (dated) and what is still open
  glossary.md      every term and every name the player sees
  inbox.md         ideas that are not shaped enough to be a feature file yet
  product/         why the app exists and the rules every feature is tested against
  progression/     stats, activities and XP, levels, Aura, classes, titles, avatar
  habits/          habits, starter packs, the daily reset, streaks, one-time quests
  failure/         what a missed day costs and how a player comes back
  guild/           guilds, raids, the ranking, showing off, privacy
  world/           tone, the world's rules, lore, the places in the app
  platform/        accounts, server authority, time, front end, indexes of tables and endpoints
```

Every folder has a `README.md`. It is that folder's **catalogue**: one row per feature file,
with its stage, its status, and where its code and tests are.

## Routing -> where a fact goes

| What you have | Where it goes |
| --- | --- |
| A rule of how a feature behaves | that feature's file, under `Rules` |
| Whether a feature is built, on which branch, where its code and tests are | the folder's `README.md`, and nowhere else |
| A rule the owner has not decided yet, or that is not built into a built feature | that feature's file, under `Proposed` |
| A decision the owner made | the rule goes in the feature file; one dated line goes in `decisions.md` under `Settled` |
| A question only the owner can answer | `[?]` in the feature file where the answer will live. If it blocks other work, also one line in `decisions.md` under `Open, blocking` |
| A name the player sees (a class, a stat, a place, a boss) | `glossary.md`; feature files use the name from there |
| A game-balance number (XP, Aura, a threshold, a cap) | the `Numbers` table of the one feature file that owns it; other files link to it |
| A table or an endpoint | the feature file that owns it; `platform/data_model.md` and `platform/api.md` only index them |
| Player-facing text (a title, a tagline, a narrator line) | not here: seed rows in migrations and `static/js/copy.js` |
| A summary of several features, for reading | `overview.md`. It owns no fact and links to the files that do |
| An idea that is not shaped yet | `inbox.md`, one or two lines, newest on top |
| A schedule, a build step, a lesson learned while building | `docs/`, not here |

## Status and stage -> written in the catalogues only

A feature's status changes more often than its rules. It lives in one place, the folder's
`README.md`, so it cannot go stale in two.

| Status | Meaning |
| --- | --- |
| `built` | on `main`, with tests |
| `branch` | built on a named branch, not merged yet |
| `planned` | in the remaining days of `docs/PLAN.md` |
| `proposed` | written down from the design draft; the owner has not decided |
| `settled` | for files that are not features: the owner decided it |

| Stage | Meaning |
| --- | --- |
| `first` | the one-week build in `docs/PLAN.md` |
| `middle` | a few more weeks, still one developer and no artist |
| `long` | the long-term vision; these live in `inbox.md` until they are shaped |

## The shape of a feature file

```
# <Feature> -> <what it does for the player, in one line>

<Two or three sentences: what it is and why it exists.>

## Rules         numbered, each one testable. For a built feature these match the code.
## Numbers       game-balance values this file owns. Placeholders until marked tuned.
## Data          the tables this feature owns.
## API           the endpoints this feature owns.
## Edge cases    what happens at the boundaries.
## Proposed      changes that are not built and not decided. Each says where it came from.
## Open          questions for the owner, each starting with [?].
```

A file leaves out the sections it does not need.

## How to write

- **Never invent.** If a number, a name or a reason is not known, write `[?]` and turn it into
  a question for the owner. A spec that guesses gets believed.
- **Built features describe the code.** If a file in a folder marked `built` disagrees with
  `main`, one of them has a bug. Say which, do not paper over it.
- **One fact in one place.** Link to a rule instead of repeating it. Move a rule instead of
  copying it.
- **Names are the owner's.** Classes, stats, places, bosses and all flavour text are the owner's
  own invention. Nothing comes from any other work. A working name that the owner has not chosen
  is marked as a placeholder in `glossary.md`.
- **Numbers are placeholders** until a `Numbers` table says `tuned`.
- **Plain words, full sentences.** Define a term in `glossary.md` the first time it is needed.
- **A decision is durable, a discussion is not.** Options still being weighed go in `Proposed`
  or `inbox.md`, never in `Rules`.

## Keeping it true

- When a feature merges to `main`, change its row in the folder's `README.md` in the same pull
  request, and check the feature file against the code.
- When the owner decides something, replace the `[?]`, add a dated line to `decisions.md` under
  `Settled`, and move the rule from `Proposed` to `Rules`.
- When an idea in `inbox.md` has grown into real content, give it a feature file and delete the
  line.
- When a feature file changes what a feature does or why, check its paragraph in `overview.md`.

## Overlap with docs/PLAN.md

`docs/PLAN.md` was written before the spec existed. It still carries a pitch, a glossary, a
data-model table, the Aura rules and an API sketch. For behaviour, the spec is the newer source.
For the schedule and the reasons behind the plan, `docs/PLAN.md` is. If the experiment sticks,
those sections of the plan should shrink to links into `spec/`.

## Where the content came from

- The code and migrations on `main` at commit `5a4fcde`, and the branch `day5_guild_raid` at
  commit `c70fdb3`, both read on 2026-12-02.
- `docs/PLAN.md` at the same commit.
- The design draft of 2026-11-23 (a private document) and the owner's decisions made while
  reviewing it. Everything taken from the draft and not yet decided is under `Proposed`.
