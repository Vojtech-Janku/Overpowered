# Pitch -> a real-life RPG where you are overpowered from the first minute

Overpowered is a habit and productivity tracker dressed as a role-playing game. Real activities
earn XP in stats, stats level up, and today's habits are waiting for the player every day. It is
built as a portfolio project and for the owner and friends, not to win a market.

## What makes it different

1. **No setup.** Register, pick a class, press "Start" on the class's pre-ticked starter habits,
   and today's habits exist. A habit is checked off with one tap. The player may change the list
   later, when they feel like it.
2. **Aura.** A stat nobody can log. It is earned by style, lost by skipping a day, and exists to
   be shown off inside the guild. See [aura](../progression/aura.md).
3. **A world, not a skin.** Rewards include pieces of story, and the app speaks in one voice that
   is both a satire of the power-fantasy genre and a serious, consistent fantasy. See
   [tone](../world/tone.md).

## The thesis -> testable

From the register page to a first checked-off habit in under 60 seconds, typing nothing but a
username and a password. One end-to-end test asserts exactly that path. See
[frontend](../platform/frontend.md).

## What it is not

- **Not connected to a fitness service.** The owner dropped the Strava connection on 2026-11-19.
  Every activity is logged in the app.
- **Not a game with its own play time.** The player's day in the app should take about a
  minute. A mini-game may come much later and is not the core (see `inbox.md`).
- **Not a business.** No ads, no payments, no growth work.

## Who it is for

The owner and a small group of friends who already know each other. Every social feature assumes
a guild of friends. Strangers are out of scope (see [privacy](../guild/privacy.md)).
