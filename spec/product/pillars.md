# Pillars -> the rules every feature is tested against

Seven rules. Each is written as a test, so a new idea can be checked against it before it gets a
feature file. When two rules pull in different directions, the lower number wins.

## Rules

1. **The tracker comes first.** The game exists to make real habits easier to keep.
   Test: does this make the player more likely to do the real thing? If it only adds time spent
   in the app, cut it.
2. **No setup, almost no upkeep.** A new player has habits the moment they start.
   Test: can a new player still check off a first habit in under 60 seconds? Does this add a step
   to the daily tap?
3. **Every number is earned.** XP and Aura come only from things the player did. The server
   works them out; no request can grant them. See
   [server authority](../platform/server_authority.md).
   Test: can any number go up without a real action?
4. **The fantasy is sincere, and the jokes are about the genre.** The app never mocks the player
   or their effort. See [tone](../world/tone.md).
   Test: could a player who has just failed feel laughed at by this text or picture?
5. **The world is consistent.** The narrator never breaks character, and the world's rules never
   bend for a joke.
   Test: does this fit `glossary.md` and [the world's rules](../world/world_bible.md)?
6. **The avatar is the reward.** Progress shows on the character before it shows in a table.
   Test: can the player see this progress on the avatar or in a title?
7. **Failure has a way back.** See [the failure folder](../failure/README.md).
   Test: after a missed day, is the first thing the player sees a way forward?

## Where each rule comes from

| Rule | Source |
| --- | --- |
| 1 | the owner's first sketch: "all vibe and mechanics are secondary to this" |
| 2, 3 | `docs/PLAN.md`: the pitch and story 4 |
| 4, 5 | `docs/PLAN.md`: the tone rules |
| 6 | the owner's first sketch: "the focus is on the user's avatar" |
| 7 | the design draft, and the owner's Monastery |

## Open

- [?] Rule 6 has nothing behind it in the first stage: there is no avatar yet. Is a level number
  and a title enough for the first stage, or does rule 6 wait for the middle stage?
