# Time -> whose day it is

Players live in different time zones, and a day must end at midnight for each of them. Every
rule about "today" in the spec means the meaning defined here.

## Rules

1. Every player has a time zone, given at registration as a named zone such as
   `Europe/Prague`.
2. **A day** is the player's local calendar day in that zone. Habit instances, the day cap on
   activities, streaks and the scoring of a day all use it.
3. **A week**, for raids, starts on Monday at 00:00 UTC for everyone (see
   [raids](../guild/raids.md)). It does not follow the player's zone.
4. All code reads the time from one injected clock. No code asks the system for the time
   directly. A test can therefore set the time.
5. Moments are stored with their time zone information, and the database connection works in
   UTC.

## Edge cases

- A day on which the clocks change has 23 or 25 hours. Because a day is a calendar date and not
  24 hours, nothing special happens.
- The player's day turns in the app at the first run of the [daily
  reset](../habits/daily_reset.md) after their midnight, not at midnight itself.
- A player cannot change their time zone (see [accounts](accounts.md)).

## Open

- [?] A raid week in UTC ends on Monday at 01:00 or 02:00 for a player in Prague. Is that
  acceptable for a group that lives in one zone? See the open question in
  [raids](../guild/raids.md).
