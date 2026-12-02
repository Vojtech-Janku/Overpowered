# Stages -> the order in which the app grows

Three stages. This file defines them and the gate between them. Which feature belongs to which
stage is written in each folder's `README.md`, in the `Stage` column, and nowhere else.

## Rules

1. **First stage** is the one-week build in `docs/PLAN.md`. Nothing in the spec may enlarge it.
   A first-stage file may only choose between ways of doing what the plan already contains.
2. **Middle stage** is a few more weeks of work, still one developer and no artist.
3. **Long stage** is the long-term vision. Its ideas stay in `inbox.md` until someone shapes
   them into feature files.
4. A stage starts only when the stage before it has passed its gate.

## Gates

| Gate | Passed when |
| --- | --- |
| First to middle | the `Definition of done` in `docs/PLAN.md` holds |
| Middle to long | the owner's friends use the app, and the experiments listed in [methodology](methodology.md) have been measured |

## Proposed

- Both gates come from the design draft. The owner has not confirmed them.

## Open

- [?] Is "friends use the app" measurable enough for the second gate? A number of players and a
  number of weeks would make it a real test.
