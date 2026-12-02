# Leaderboard -> the guild ranked by Aura

Aura exists to be shown off. The leaderboard is where a player sees how their Aura compares
with their friends'. It is the "flex" half of the pitch.

## Rules

Planned in `docs/day-5.md`. Not built.

1. The leaderboard ranks the members of one guild by their total Aura, highest first.
2. Members with the same Aura share a rank.
3. Aura totals are worked out from the XP ledger at the moment of the request. No total is
   stored (see [aura](../progression/aura.md)).
4. Only members of a guild can see its leaderboard.

## API

| Endpoint | Returns |
| --- | --- |
| `GET /api/guilds/{id}/leaderboard` | the guild's members with their Aura and rank |

## Proposed

From the design draft.

- Show the Aura earned this week beside the total, so that a member who joined late can still
  win a week.
- Never show a list of who lost Aura, and never show visits to the
  [Monastery](../failure/monastery.md). See [privacy](privacy.md).

## Open

- [?] What does a row show besides the name, the Aura and the rank: the class, the level, a
  title?
- [?] A ranking can discourage the member in last place (see row 8 in
  [methodology](../product/methodology.md)). Is the weekly column enough to soften that?
