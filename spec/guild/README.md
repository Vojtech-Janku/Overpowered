# Guild -> playing together

Everything that involves more than one player: forming a guild, the weekly boss, the ranking,
showing off, and what others may see.

This is the folder's catalogue. Status and code locations are written here and nowhere else.
The labels are explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [guilds.md](guilds.md) | Creating, joining and leaving a guild; the invite code | first | `branch` `day5_guild_raid` | `guild/GuildService.java`, `guild/GuildController.java`, `V5__guild_boss_raid.sql`; `GuildIntegrationTest` |
| [raids.md](raids.md) | The boss of the week, hits, the killing blow, the end of the week | first | `branch` `day5_guild_raid` for rules 1 to 6; `planned` for rules 7 to 13 | `guild/RaidService.java`, `guild/RaidController.java`, `V5.1__bosses.sql`; `RaidIntegrationTest` |
| [leaderboard.md](leaderboard.md) | The guild ranked by Aura | first | `planned` | none |
| [flex_and_salute.md](flex_and_salute.md) | Showing a deed to the guild and being acknowledged | middle | `proposed` | none |
| [privacy.md](privacy.md) | What other players may see | middle | `proposed` | none |

## What is missing on the branch

Read on 2026-12-02 at commit `c70fdb3`:

- No code writes a hit, so a boss never loses health. Steps 6 to 13 of `docs/day-5.md` are open.
- There is no test with concurrent hits yet. That test is the proof of story 2 in
  `docs/PLAN.md`.
- The status window does not show the guild or the raid.
- There is no screen for guilds or raids.
