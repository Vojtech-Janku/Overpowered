# Glossary -> every term, and every name the player sees

One word for one thing, everywhere: in the spec, in the code and on the screen. A name the
player sees is the owner's own invention. A working word that the owner has not chosen is
marked `placeholder`.

## The owner's glossary

Decided on 2026-11-21, in `docs/PLAN.md`.

| Term | Meaning | Example | Specified in |
| --- | --- | --- | --- |
| Habit | a recurring goal: daily in the first stage, weekly later | "run 2 km every day" | [daily habits](habits/daily_habits.md) |
| Quest | a one-time goal | "run your first 10 km" | [quests](habits/quests.md) |
| Activity | a record of something the player did, in real-world units | "ran 5.3 km at 07:40" | [activities and XP](progression/activities_and_xp.md) |
| XP event | what the player earned, per stat, and why | "+50 Vitality, from an activity" | [activities and XP](progression/activities_and_xp.md) |

Habits and quests are goals. An activity is the evidence. One activity can count towards
several goals at once.

## Words of the game

| Term | Meaning | Specified in |
| --- | --- | --- |
| Stat | one area in which the player grows | [stats](progression/stats.md) |
| XP | experience points: what an activity earns in a stat; it never goes down | [activities and XP](progression/activities_and_xp.md) |
| Level | XP in a stat, read on a curve | [levels](progression/levels.md) |
| Aura | the stat nobody can log: earned by style, lost by skipping a day | [aura](progression/aura.md) |
| Class | a starter pack and a flavour, never a restriction | [classes](progression/classes.md) |
| Starter pack | the ready-made habits a class offers a new player | [starter habits](habits/starter_habits.md) |
| Threshold | the amount that counts as doing a habit once, and that one tap logs | [daily habits](habits/daily_habits.md) |
| Habit instance | one habit on one day: open, done or failed | [daily habits](habits/daily_habits.md) |
| Tap | checking off a habit instance with one press | [daily habits](habits/daily_habits.md) |
| Day | the player's local calendar day | [time](platform/time.md) |
| Daily reset | the job that closes yesterday and opens today | [daily reset](habits/daily_reset.md) |
| Perfect day | a day on which every habit instance was done | [aura](progression/aura.md) |
| Missed day | a day on which no habit instance was done | [missed days](failure/missed_days.md) |
| Overkill | an activity of at least twice the threshold of a habit it checks off | [aura](progression/aura.md) |
| Streak | how many days in a row a habit has been done | [streaks](habits/streaks.md) |
| Guild | a group of players who share an invite code | [guilds](guild/guilds.md) |
| Raid | one guild's fight against one boss for one week | [raids](guild/raids.md) |
| Boss | the enemy of a raid | [raids](guild/raids.md) |
| Hit | one activity's damage to a boss | [raids](guild/raids.md) |
| Killing blow | the one hit that takes a boss to zero | [raids](guild/raids.md) |
| Leaderboard | the guild ranked by Aura | [leaderboard](guild/leaderboard.md) |
| Status window | the one response that feeds the home screen | [frontend](platform/frontend.md) |

## Words that exist only in proposals

| Term | Meaning | Whose word | Specified in |
| --- | --- | --- | --- |
| Flex | showing one deed to the guild | the owner's sketch | [flex and salute](guild/flex_and_salute.md) |
| Salute | another member's acknowledgement of a flex | the owner's sketch | [flex and salute](guild/flex_and_salute.md) |
| Monastery | the place where lost Aura can be won back | the owner's sketch | [monastery](failure/monastery.md) |
| Atonement | the small act that wins Aura back | the owner's sketch | [monastery](failure/monastery.md) |
| Title | a heroic name made from the player's record | the owner's sketch | [titles](progression/titles.md) |
| Avatar | the character that shows the player's progress | the owner's sketch | [avatar](progression/avatar.md) |
| Place | a page of the app, as a location in the world | the owner's sketch ("locations") | [places](world/places.md) |
| Reserve day | a missed day that costs nothing | `placeholder` | [missed days](failure/missed_days.md) |
| Pause | time away that the player declares in advance | `placeholder` | [pause](failure/pause.md) |
| Dormant | a character whose player has been away; nothing more is lost | `placeholder` | [missed days](failure/missed_days.md) |
| Codex | the page where unlocked lore can be read again | `placeholder` | [lore](world/lore.md) |

## Names the player sees

| Kind | Names | Whose | Where they live |
| --- | --- | --- | --- |
| Stats | Strength, Vitality, Intelligence, Dexterity, Charisma, Aura | the owner's | migrations `V1`, `V1.1`, `V2` |
| Classes | Fighter, Sorcerer, Bard | the owner's | migration `V2` |
| Activity types and habit titles | see the migrations | the owner's | migrations `V1`, `V1.1`, `V4` |
| Bosses | Shambler the Mindless; Flagellant saint; Tweaker the Unpredictable; Obscourge, the travelling darkness | the owner's | migration `V5.1`, on the branch `day5_guild_raid` |
| Places | Dungeon, Aura Farm, Market, Monastery | the owner's sketch | not in the app yet |
| Places | Archive | `placeholder` | not in the app yet |

## Open

- [?] What is a guild called inside the world?
- [?] Does the narrator have a name?
- [?] The four `placeholder` words above need the owner's own words before a player sees them.
