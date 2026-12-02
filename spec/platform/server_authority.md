# Server authority -> the client says what happened, the server decides what it is worth

Players compare numbers, so the numbers must mean the same thing for everyone. The client never
states XP or Aura. It states an activity or a tap, and the server validates it and works out
the rest. These are stories 1 and 4 of `docs/PLAN.md`.

## Rules

### No request grants a number

1. There is no endpoint that grants XP, a level or Aura.
2. A client can do two things that earn: submit an activity, or tap a habit. Both end in the
   same code path, which derives the XP (see
   [activities and XP](../progression/activities_and_xp.md)).
3. Aura cannot be submitted in any form. It is only ever derived (see
   [aura](../progression/aura.md)).

### Limits

4. Every activity is checked against a cap per activity and a cap per day for its type. The
   numbers are in [activities and XP](../progression/activities_and_xp.md).
5. An activity over a cap is rejected whole. Nothing is stored and nothing is cut down.
6. While the day cap is checked, the player's own row is locked, so two requests arriving at
   the same moment cannot both slip under the cap.

### The same submission twice

7. Every activity submission carries a `clientRequestId`: a random identifier that the client
   makes once per submission and sends again on every retry.
8. A submission whose `clientRequestId` the player has used before is not stored again. The
   first activity is returned, and no XP is paid a second time.
9. A habit tap needs no identifier from the client. The server derives one from the habit
   instance, so a double tap is the same submission.
10. Two database rules back this up: a player can have each `clientRequestId` once, and an
    activity can pay each stat once.

### The ledger

11. XP events are only ever added. Totals, levels and Aura are worked out from them when they
    are asked for. No total is stored, so no total can drift from the events.

## Edge cases

- Two requests with the same `clientRequestId` that arrive at exactly the same moment: one
  succeeds, and the other fails with a server error instead of returning the first activity.
  The check for a repeat runs before the lock. `docs/PLAN.md` records this as step 9 of day 2,
  left for later, together with its test.
- A repeat is recognised by the identifier alone. If the body differs from the first
  submission, the first activity is still returned.

## Proposed

From the design draft.

- **Honesty among friends.** Since the Strava connection was dropped, everything is the
  player's own word. Tapping without doing the thing cannot be prevented in a group of friends;
  it can only be made unprofitable (the caps) and visible. Idea: a timer in the app as proof
  for habits measured in minutes. See `inbox.md`.

## Open

- [?] When does the concurrent-retry case get fixed? It is the proof of story 1.
- [?] Should the guild be able to see whether an activity was typed in or made by a tap?
