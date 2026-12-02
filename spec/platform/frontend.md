# Front end -> the screens, and the 60-second path

The front end is small on purpose: plain JavaScript served by the app itself, no framework.
`docs/PLAN.md` gives it one day (day 6). Almost everything the server can do has no screen yet.

## Rules

### What exists

1. The login page: a form with a username and a password.
2. The register page: username, display name, password, time zone and class. The time zone is
   filled in from the browser. The classes come from the server.
3. The home page is a placeholder. It greets the player by display name, names their time zone,
   and has a log-out button.

### The status window

4. One request gives the home screen everything it shows: `GET /api/me/status`.
5. Today it returns the player's class code, every stat with its level, and today's habits:
   `{classCode, stats: [{code, totalXp, level, xpIntoLevel, xpForNextLevel}], habits: [...]}`.
   The habits are the same list as in [daily habits](../habits/daily_habits.md).

### Planned in docs/PLAN.md, day 6

6. Picking a class, and pressing "Start" on its pre-ticked starter habits.
7. The status window: the stats with their levels, and Aura.
8. Today's habits, each checked off with one tap.
9. Switching a habit on or off.
10. The raid: the boss's health as a bar.
11. The leaderboard.
12. One pass over all player-facing text for [tone](../world/tone.md).
13. The app can be installed on a phone's home screen.

### The 60-second test

14. One end-to-end test walks the path of the thesis: from the register page to a first
    checked-off habit in under 60 seconds, typing nothing but a username and a password. It
    must pass before the first stage is done.

## Edge cases

- The status window does not return the player's name, the name of the class, the names of the
  stats or the units of the habits. A screen that shows them needs other requests, or the
  response has to grow.
- The status window does not include the guild or the raid yet.

## Proposed

From the owner's sketch and the design draft.

- **Places.** The screens become locations in the world: see [places](../world/places.md).
- **Yesterday's result on the first screen.** What the day that just closed was worth in Aura
  (see [loops](../product/loops.md)).

## Open

- [?] Which screens can be cut if day 6 runs short? `docs/PLAN.md` names the install on the
  home screen and creating your own habits as the first to go.
- [?] Rule 14 says "typing nothing but a username and a password". See the open questions in
  [accounts](accounts.md).
- [?] Logging an activity that is not a habit, and the activity history, have endpoints and no
  planned screen. Are they part of day 6?
