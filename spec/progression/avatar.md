# Avatar -> the character that shows the player's progress

The owner's sketch puts the avatar at the centre: it "changes stature, equipment, aura and
effects", and is "supposed to look both extremely cool and absurd". There is one developer and
no artist, so the look has to be worked out from numbers instead of being drawn item by item.

## Proposed

From the design draft. None of it is built.

1. The avatar is one dark silhouette per class. Everything else about its look is computed from
   the player's own numbers.
2. What drives each part of the look:

   | Part | Driven by | Can it shrink? |
   | --- | --- | --- |
   | Stature | the player's levels; shown next to a bystander of ordinary size | no |
   | Equipment | simple shapes at fixed points (head, back, hand); for example a cape whose length follows the streak | only what follows a streak |
   | Glow | the Aura total: its size, colour and pulse | yes; lost Aura visibly dims, which is feedback without words |
   | Effects | recent deeds, such as a perfect day or a killing blow; they fade within days | they fade by design |

3. The absurd look comes from escalation. Each tier adds one new kind of excess, not more of
   the same.
4. Nothing on the avatar is bought. It only reflects what the player did.

## Open

- [?] There is no overall character level today, only a level per stat (see
  [levels](levels.md)). What drives stature: the sum of the stat levels, or the highest one?
- [?] The tiers and what each one adds are the owner's to invent.
- [?] Rule 6 in [pillars](../product/pillars.md) says the avatar is the reward. Does a first
  version of the avatar belong in the first stage after all?
