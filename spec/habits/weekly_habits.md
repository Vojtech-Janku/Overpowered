# Weekly habits -> "three sessions a week" instead of "every day"

Some goals are weekly by nature. Training three times a week is healthy; training every day is
not, and a daily habit that counts four rest days as failures punishes the right behaviour.
`docs/PLAN.md` drops weekly habits from the first stage and lists them as a stretch.

## Rules

Decided by the owner in the glossary of `docs/PLAN.md` (2026-11-21):

1. A habit is a recurring goal: daily in the first stage, weekly later.

Nothing else is decided, and nothing is built. The `habit` table has a frequency that only
allows daily today (see [daily habits](daily_habits.md)).

## Proposed

From the design draft.

2. A weekly habit has a target count, such as three sessions, and a period of one week.
3. The server counts the matching activities in the week. At most one counts per day, so three
   taps on Sunday night count as one.
4. A weekly habit does not take part in the "perfect day" (see
   [aura](../progression/aura.md)). Meeting the weekly target pays Aura of its own.
5. Physical habits in the class starter packs become weekly once this exists.

## Open

- [?] Whose week: the player's local week, or the UTC week that the [raid](../guild/raids.md)
  uses?
- [?] How does a weekly habit count towards a [streak](streaks.md): in weeks?
- [?] How much Aura does a met weekly target pay?
