# Decisions -> what the owner has settled, and what blocks other work

A decision is durable; a discussion is not. This file lists decisions with their dates, newest
first, so that nobody reopens one by accident. The rule that follows from a decision is written
in the feature file named; this file only points to it.

## Settled

| Date | Decision | Where the rule is |
| --- | --- | --- |
| 2026-12-01 | A player can leave their guild; past hits and Aura stay. On the branch `day5_guild_raid`. | [guilds](guild/guilds.md) |
| 2026-12-01 | A raid week starts on Monday at 00:00 UTC for every guild. On the branch. | [raids](guild/raids.md) |
| 2026-12-01 | A boss's health is its health per member times the members at the moment the raid is created. On the branch. | [raids](guild/raids.md) |
| 2026-11-27 | Starter habits are chosen after registering and copied into the player's own habits. | [starter habits](habits/starter_habits.md) |
| 2026-11-24 | The Monastery is a purgatory: stop, reflect, move on. It makes no jokes, and it shows other characters who struggle with failure and regret. | [monastery](failure/monastery.md), [tone](world/tone.md) |
| 2026-11-24 | Habits are rows of their own for each player. There is no shared catalogue. | [daily habits](habits/daily_habits.md) |
| 2026-11-23 | The stats are Strength, Vitality, Intelligence, Dexterity and Charisma, plus Aura. Agility and Artistry were replaced. | [stats](progression/stats.md) |
| 2026-11-21 | The glossary: habit, quest, activity, XP event. | [glossary](glossary.md) |
| 2026-11-19 | No connection to Strava. Every activity is logged in the app. | [pitch](product/pitch.md), [server authority](platform/server_authority.md) |
| 2026-11-14 | The pivot to Overpowered: no setup, classes with starter packs, Aura, an over-the-top tone. Penalty quests are replaced by losing Aura. | [pitch](product/pitch.md), [aura](progression/aura.md) |
| 2026-11-14 | All names and flavour text are the owner's own invention. Nothing comes from any other work. | [tone](world/tone.md), [glossary](glossary.md) |
| 2026-11-11 | The owner writes the core code from day 2 on. The four stories are the owner's own code. | `CLAUDE.md`, `docs/PLAN.md` |

Decisions made on a branch can still change until the branch is merged.

## Open, blocking

Questions that hold up other work, in the order in which they block it. Each one lives as a
`[?]` in the file named, where the answer will be written.

1. **How much damage does a hit do?** The XP the activity paid, or one fixed amount per habit.
   It blocks the rest of day 5. See [raids](guild/raids.md).
2. **Is the endless loss of Aura during an absence intended, and can Aura go below zero?** The
   code does both today. See [missed days](failure/missed_days.md) and
   [aura](progression/aura.md).
3. **Should a tap be able to check off a second habit and pay an overkill?** The code does this
   today, and a comment in it says otherwise. See [daily habits](habits/daily_habits.md).
4. **Is the stat set final?** A change gets more expensive with every stored event. See
   [stats](progression/stats.md).
5. **What does a new player type?** The thesis says a username and a password; the form also
   asks for a display name, and registering does not log the player in. It blocks the 60-second
   test. See [accounts](platform/accounts.md).
6. **Which endpoint lists the activity types?** The screens of day 6 need it. See
   [activities and XP](progression/activities_and_xp.md).
7. **How many starter habits does a class have?** The plan says three to five; each pack has
   two. See [starter habits](habits/starter_habits.md).
8. **The first four questions about the world.** They block all story text and the tone pass.
   See [the world's rules](world/world_bible.md).
9. **The taglines of the classes.** See [classes](progression/classes.md).
10. **Which streak pays the milestones?** Each habit's own, or one for the player. See
    [streaks](habits/streaks.md).

## Every other open question

Every question for the owner starts with `[?]`. To list them all:

```bash
grep -rn "\[?\]" spec/
```
