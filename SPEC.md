# Overpowered -> the project on one page

Read this page and you know what the project is, what it is for and how it works. It is short
on purpose. The rules for changing it are at the bottom.

## What it is

A habit tracker dressed as a role-playing game. You do real things, such as a run or a page of
a book. You tell the app with one tap. Your character earns XP and levels up. The tone is an
over-the-top power fantasy that takes itself completely seriously.

## Goals

1. **A portfolio project.** It shows Spring Boot, PostgreSQL and Docker, for Java back-end job
   applications. The owner writes the core code and must be able to explain every line.
2. **A tracker that friends really use.** It is built for a small group of friends, not for a
   market.
3. **No setup.** Other habit apps make you define everything first. Here you register, pick a
   class, press one button, and today's habits are waiting. The test: from the register page to
   a first checked-off habit in under 60 seconds.

## How it works

The whole app is this chain:

1. **Habit.** A daily goal with a size, such as "run 2 km". Every class starts with a ready-made
   pack of them.
2. **Tap.** One press says "I did it".
3. **XP.** The server works out what that was worth and adds it to a stat: Strength, Vitality,
   Intelligence, Dexterity or Charisma. Stats level up. XP is never taken away.
4. **Aura.** A sixth stat that nobody can log. A day with every habit done raises it. A day
   with nothing done lowers it. It is the only number that can fall, and it is the one friends
   compare.
5. **Guild.** Friends join with an invite code and fight one boss per week. Everything a member
   does is a hit on the boss.

## Methods

- **The server decides every number.** The app only reports what you did. That keeps the
  numbers comparable between friends.
- **A day is your own local day.** The app closes your day at your midnight and opens the next.
- **Built with** Java 25, Spring Boot 4, PostgreSQL, Docker, and plain JavaScript for the
  screens.
- **Built in** one week of work, planned day by day in `docs/PLAN.md`.
- **All names and story are original.** Nothing is taken from other games, books or shows.

## Where it stands

As of 2026-12-02.

| Part | State |
| --- | --- |
| Accounts and classes | built |
| Activities, XP and levels | built |
| Habits, the end of the day, streaks, Aura | built |
| Guild and the weekly boss | half built, on the branch `day5_guild_raid` |
| Screens | only login and register |

## Ideas for later

Not built and not decided. One line each; the detail waits until we get there.

- A kinder way to fail: a few free skips, and the Monastery, a quiet place to win lost Aura
  back.
- An avatar and heroic titles that show your progress.
- A world with its own story and places.
- Weekly habits, and one-time goals called quests.

## How this page grows

1. This is the only spec file. Everything starts here.
2. Add a little at a time, and only what we understand and agree on.
3. When a section grows past about one screen, move it into its own file and leave two lines
   and a link here.
4. If something is not decided, write it as a question, not as a rule.
