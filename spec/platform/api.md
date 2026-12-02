# API -> an index of the endpoints

This file only says which feature file owns each endpoint. The body, the response and the
errors of an endpoint are written in the owning file, under `API`, and nowhere else.

## Rules

1. Every endpoint under `/api/` needs a logged-in player, except the three marked open below.
2. Every request that changes something carries a CSRF token (see [accounts](accounts.md)).
3. An error is returned as a problem document with a status code and a `detail` text.
4. No endpoint grants XP, a level or Aura (see [server authority](server_authority.md)).

## Endpoints

| Endpoint | What it does | Owned by |
| --- | --- | --- |
| `POST /api/auth/register` (open) | Register | [accounts](accounts.md) |
| `GET /api/auth/csrf` (open) | Get a CSRF token | [accounts](accounts.md) |
| `POST /login` | Log in | [accounts](accounts.md) |
| `GET /api/me` | Who am I | [accounts](accounts.md) |
| `GET /api/classes` (open) | List the classes | [classes](../progression/classes.md) |
| `GET /api/me/status` | The status window | [frontend](frontend.md) |
| `POST /api/activities` | Log an activity | [activities and XP](../progression/activities_and_xp.md) |
| `GET /api/activities` | My activities | [activities and XP](../progression/activities_and_xp.md) |
| `GET /api/me/starter-habits` | The pack of my class | [starter habits](../habits/starter_habits.md) |
| `POST /api/me/starter-habits` | Start with the chosen habits | [starter habits](../habits/starter_habits.md) |
| `GET /api/habits` | Today's list | [daily habits](../habits/daily_habits.md) |
| `POST /api/habits/{instanceId}/complete` | The tap | [daily habits](../habits/daily_habits.md) |
| `GET /api/me/habits` | All my habits | [daily habits](../habits/daily_habits.md) |
| `PATCH /api/me/habits/{id}` | Switch a habit on or off | [daily habits](../habits/daily_habits.md) |
| `POST /api/me/habits` | Create a habit | [own habits](../habits/own_habits.md) |
| `POST /api/guilds` | Create a guild | [guilds](../guild/guilds.md) |
| `POST /api/guilds/join` | Join a guild | [guilds](../guild/guilds.md) |
| `POST /api/guilds/leave` | Leave my guild | [guilds](../guild/guilds.md) |
| `GET /api/me/guild` | My guild | [guilds](../guild/guilds.md) |
| `GET /api/guilds/{guildId}/raid` | The raid of the week | [raids](../guild/raids.md) |
| `GET /api/guilds/{id}/leaderboard` | The guild ranked by Aura | [leaderboard](../guild/leaderboard.md) |

Whether an endpoint is built is not written here. An endpoint has the status of the file that
owns it, and that status is in the owning folder's `README.md`.

## Edge cases

- Two families of paths exist for habits: `/api/habits` for today's instances and the tap, and
  `/api/me/habits` for the habits themselves.

## Open

- [?] An endpoint that lists the activity types (see
  [activities and XP](../progression/activities_and_xp.md)).
- [?] `docs/PLAN.md` promises `/swagger-ui.html`. Is the generated API page part of the first
  stage?
