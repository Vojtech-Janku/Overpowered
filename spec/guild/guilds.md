# Guilds -> a small group of friends who play together

A guild is a group of players who share one invite code. It exists so that friends can fight a
weekly boss together (see [raids](raids.md)) and compare Aura (see
[leaderboard](leaderboard.md)).

## Rules

1. A player is in at most one guild.
2. Any player who is not in a guild can create one by giving it a name. The creator becomes its
   first member. Guild names do not have to be unique.
3. Every guild has one invite code. It is made when the guild is created, and it never expires
   or changes.
4. A player who is not in a guild joins one by entering its invite code. The match is exact and
   case-sensitive.
5. A player can leave their guild at any time. Leaving removes the membership and nothing else:
   past hits and earned Aura stay, because they are the player's history.
6. A guild has no owner and no roles. The creator leaving is the same as anyone leaving.
7. A guild with no members stays in the database. Anyone who still has its code can join it.

## Numbers

| What | Value |
| --- | --- |
| Longest guild name | 64 characters |
| Invite code | 8 characters, drawn at random from `23456789ABCDEFGHJKLMNPQRSTUVWXYZ` (no 0, 1, I or O, which are easy to confuse) |

## Data

| Table | Columns | Rules |
| --- | --- | --- |
| `guild` | `id`, `name`, `invite_code`, `created_at` | `invite_code` is unique |
| `guild_member` | `user_id`, `guild_id`, `joined_at` | `user_id` is the primary key, which is what enforces rule 1 |

## API

All four need a logged-in player.

| Endpoint | Body | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/guilds` | `{"name"}` | 201 with the guild | 400 blank or too long; 409 already in a guild |
| `POST /api/guilds/join` | `{"inviteCode"}` | 200 with the guild | 400; 404 no guild with that code; 409 already in a guild |
| `POST /api/guilds/leave` | none | 204 | 404 not in a guild |
| `GET /api/me/guild` | none | 200 with the guild | 404 not in a guild |

The guild in a response is `{id, name, inviteCode, memberCount}`.

## Edge cases

- Two requests that try to put the same player into two guilds at once: the primary key lets
  one through, and the other gets 409.
- A player who is already in a guild and enters an unknown code gets 404, not 409, because the
  code is looked up first.
- If a freshly drawn invite code is already taken, a new one is drawn, up to five times.

## Proposed

- A list of the guild's members. The ranking will show them anyway (see
  [leaderboard](leaderboard.md)).
- A limit on guild size (design draft: the app is for small groups of friends).

## Open

- [?] What is a guild called inside the world? See question 7 in
  [the world's rules](../world/world_bible.md).
- [?] Should an invite code be accepted in lower case too? Players will type it by hand.
- [?] Should a guild with no members be removed, or its code retired?
- [?] Is there a largest guild size?
