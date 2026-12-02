# Failure -> what a missed day costs, and how a player comes back

A tracker loses people at the moment after a failure. This folder holds the cost of failing and
every way back from it. Rule 7 in [pillars](../product/pillars.md) is the test for all of it.

This is the folder's catalogue. Status and code locations are written here and nowhere else.
The labels are explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [missed_days.md](missed_days.md) | What a skipped day costs; limits on the loss | first | `built` for the rules; the limits are `proposed` | `habit/HabitService.java` (`rollOver`); no test covers the missed day yet |
| [pause.md](pause.md) | Stepping away for illness or a holiday | middle | `proposed` | none |
| [monastery.md](monastery.md) | Winning part of the lost Aura back | middle | `proposed`; the owner settled its character on 2026-11-24 | none |

## What is missing today

- Nothing limits the loss of Aura during a long absence (see the edge cases in
  [missed_days.md](missed_days.md)).
- A player has no way back after a loss except to keep going.
