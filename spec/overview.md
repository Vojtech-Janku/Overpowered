# Overview -> the whole app on one page

This page is a summary for reading from top to bottom. It owns no fact. Every rule, number and
name it mentions lives in the file it links to. If this page disagrees with a feature file, the
feature file is right, and this page needs fixing.

## What Overpowered is

Overpowered is a habit and productivity tracker dressed as a role-playing game. You do real
things, the app turns them into XP, and your character grows. It is built as a portfolio
project and for the owner and a small group of friends. See [pitch](product/pitch.md).

Three things make it different from other trackers of this kind:

1. **No setup.** You register, pick a class, press one button, and today's habits exist.
2. **Aura.** A stat nobody can log. You earn it by style and lose it by skipping a day.
3. **A world, not a skin.** The app speaks in one voice, a satire of power fantasies that is
   also a serious fantasy, and rewards include pieces of story.

The promise is testable: from the register page to a first checked-off habit in under 60
seconds.

## The idea in five steps

1. You do something real: a run, a page of a book, a drawing.
2. You tell the app with one tap on a habit, or by logging an activity.
3. The server works out the XP. XP goes into stats, and stats level up. XP never goes down.
4. When your day ends, the app scores it. A perfect day pays Aura. A day with nothing done
   costs Aura.
5. Every activity is also a hit on your guild's boss of the week, and the guild is ranked by
   Aura.

## A day in the app

Open the app. Today's habits are already there. Read what yesterday was worth. Tap what you
have done. See the XP arrive. Leave. The whole visit should take about a minute. See
[loops](product/loops.md).

## The first stage -> the one-week build

This is what `docs/PLAN.md` builds. How far each part has come is in the `README.md` of its
folder.

### Getting in

- **How it works.** You register with a username, a password, a display name, your time zone
  and a class. Then you are shown the starter habits of your class, already ticked, and press
  "Start". See [accounts](platform/accounts.md), [classes](progression/classes.md) and
  [starter habits](habits/starter_habits.md).
- **Why.** The owner's complaint about habit apps is the effort of setting them up. A class is
  a ready-made answer to "what should I track?". It is a starter pack and a flavour, never a
  restriction: a Fighter can still log study.

### Habits and the tap

- **How it works.** A habit is a recurring goal with a threshold, such as "run 2 km". Each day
  it appears once on your list, and one tap checks it off. You can also log an activity by
  hand, and it checks off every habit it is big enough for. You can add habits of your own and
  switch any habit off. See [daily habits](habits/daily_habits.md) and
  [own habits](habits/own_habits.md).
- **Why.** The daily list is the screen you see most, so it has to cost almost nothing to use.
  Changing the list is allowed at any time and required at no time.

### Activities, XP, stats and levels

- **How it works.** An activity is what you did, in real units. Each activity type pays XP into
  one or more of five stats: Strength, Vitality, Intelligence, Dexterity and Charisma. Each
  stat has its own level, and each level costs more than the one before. See
  [activities and XP](progression/activities_and_xp.md), [stats](progression/stats.md) and
  [levels](progression/levels.md).
- **Why.** You state what you did, never what it is worth. XP is kept as a list of events that
  only grows, so your real work can never be taken away.

### Aura

- **How it works.** Aura is the sixth stat. It rises for a perfect day, for doing at least
  twice what a habit asked, and for landing the last hit on a boss. It falls for a day on which
  nothing was done. See [aura](progression/aura.md).
- **Why.** Aura is the stake that replaced penalty quests. It is the one number that can fall,
  which is what makes it worth comparing. Because no request can state it, it cannot be faked.

### The end of the day, and streaks

- **How it works.** A day is your own local day. A job closes it: habits left undone are
  marked as failed, the day is scored for Aura, and the list for the new day is made. Each
  habit also counts how many days in a row it has been done. See
  [daily reset](habits/daily_reset.md), [streaks](habits/streaks.md) and
  [time](platform/time.md).
- **Why.** Friends live in different time zones, and midnight has to be midnight for each of
  them. Paying the day's Aura at the close gives tomorrow's first screen a reason to be opened.

### Missing a day

- **How it works.** A day on which you did at least one habit costs nothing, however many you
  left. A day on which you did none costs Aura. See [missed days](failure/missed_days.md).
- **Why.** One light habit keeps a rest day safe. The cost of a truly empty day is the stake.
  How kind this should be is still open; see "A kinder way to fail" below.

### The guild, the raid and the ranking

- **How it works.** Friends form a guild with an invite code. Each week the guild meets one
  boss, whose health grows with the number of members. Every activity a member logs is a hit.
  The one hit that brings the boss to zero is the killing blow and pays Aura. If the boss
  survives the week, nobody loses anything. The guild's members are ranked by Aura. See
  [guilds](guild/guilds.md), [raids](guild/raids.md) and [leaderboard](guild/leaderboard.md).
- **Why.** A shared goal makes people act on days when their own habits are not reason enough.
  The ranking is where Aura gets shown off.

### The screens

- **How it works.** Plain JavaScript, no framework. One response, the status window, feeds the
  home screen: your stats with their levels, your Aura and today's habits. The planned screens
  are the class pick, the status window, today's list, a bar for the boss's health and the
  ranking. See [frontend](platform/frontend.md).
- **Why.** The week belongs to the back end. The front end has to be just enough to pass the
  60-second test.

### The rules underneath

- **How it works.** No request can grant XP, a level or Aura. Every activity is checked against
  a cap per activity and a cap per day. The same submission sent twice is stored once. See
  [server authority](platform/server_authority.md).
- **Why.** Players compare their numbers, so a number has to mean the same for everyone.

## Later stages -> where it is meant to go

None of this is built. Most of it comes from the owner's first sketch and the design draft, and
much of it is not decided. Each file says what is decided.

### A kinder way to fail

- **The idea.** A few free skips each week. A limit on how much an absence can cost. A way to
  step away for illness or a holiday. And the Monastery: a quiet place where a player who lost
  Aura does one small act and wins part of it back. See [missed days](failure/missed_days.md),
  [pause](failure/pause.md) and [monastery](failure/monastery.md).
- **Why.** People leave a tracker in the moment after a failure. The owner has settled the
  Monastery's character: a purgatory, where you stop, reflect and move on, shown through other
  characters who struggle with failure and regret.

### Rewards you can see

- **The idea.** A stream of heroic titles made from your real record. An avatar whose look is
  worked out from your numbers: its stature from your levels, its glow from your Aura. See
  [titles](progression/titles.md) and [avatar](progression/avatar.md).
- **Why.** The owner's sketch puts the avatar at the centre, "extremely cool and absurd". There
  is no artist, so the look has to be computed, not drawn item by item.

### A world

- **The idea.** One voice everywhere, with written rules for it. A short set of answers about
  the world that every text must agree with. Pieces of lore given for real deeds. The pages of
  the app become places: the Dungeon, the Aura Farm, the Market, the Monastery, and a place to
  read lore again. See [tone](world/tone.md), [the world's rules](world/world_bible.md),
  [lore](world/lore.md) and [places](world/places.md).
- **Why.** The owner wants "a connected living world and not just a fantasy themed interface".
  All of the text is the owner's to write, so each of these files says how much writing it
  asks for.

### More kinds of goal

- **The idea.** Habits with a weekly target, such as three sessions a week. One-time goals,
  which the owner's glossary calls quests. See [weekly habits](habits/weekly_habits.md) and
  [quests](habits/quests.md).
- **Why.** Not every goal is daily. A daily habit that counts rest days as failures punishes
  the right behaviour.

### More of the guild

- **The idea.** Showing a deed to the guild and being saluted for it, without free text. Rules
  for what others may see. See [flex and salute](guild/flex_and_salute.md) and
  [privacy](guild/privacy.md).
- **Why.** Showing off must never become a way to make Aura out of nothing, and habits can be
  personal.

### Further out

Seasons, items and a market, more classes, a pact that stakes Aura on a goal, a mini-game. These
are one or two lines each in [inbox](inbox.md) until someone shapes them.

## Why it is built this way

- **The tracker comes first.** The game exists to make real habits easier to keep. Anything
  that only adds time in the app is cut. See [pillars](product/pillars.md).
- **Only Aura can be lost.** XP and levels record real work, so they never go down. The stake
  is a number that stands for standing, not for effort.
- **The numbers are honest.** The server derives every number, because the whole point of a
  guild is comparing them.
- **It is for friends.** Every social feature assumes a small group who know each other. That
  is why there is no moderation, no public profile and no free text.
- **The evidence decides what is core.** Recording your own progress, streaks that can be
  repaired, a few allowed skips and a small group have controlled studies behind them. Losing
  Aura and surprise rewards are supported only for short periods, so they are treated as
  experiments to be measured. See [methodology](product/methodology.md).
- **The jokes are about the genre.** The fantasy is sincere, and the app never mocks the player
  or their effort. The Monastery is the one place where the jokes stop.
- **One developer, no artist.** Rewards are text and computed looks, and the amount of story is
  limited by what the owner can write.

## Where it stands

- What is built, on which branch, and where its code is: the `README.md` of each folder.
- What gets built next, and when: `docs/PLAN.md`.
- What the owner has settled, and the questions that block other work:
  [decisions](decisions.md).
- How the three stages follow each other: [stages](product/stages.md).
- How the spec itself is organised: [README](README.md).
