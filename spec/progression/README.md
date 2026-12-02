# Progression -> how real actions turn into a character

The numbers of the game: what an activity earns, how XP becomes levels, what Aura is, and what
a class means. The rewards a player can see, titles and the avatar, are here too.

This is the folder's catalogue. Status and code locations are written here and nowhere else.
The labels are explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [stats.md](stats.md) | The six stats and what each stands for | first | `built`; the set itself is still open | `V1__users_stats_activity_types.sql`, `V1.1__units_activity_types.sql`, `V2__classes_aura.sql`; `ActivityFlowIntegrationTest` |
| [activities_and_xp.md](activities_and_xp.md) | Logging an activity, the XP it earns, the ledger, the caps | first | `built` | `activity/ActivityService.java`, `activity/ActivityController.java`, `V3__activities_xp_events.sql`; `ActivityFlowIntegrationTest` |
| [levels.md](levels.md) | The level curve | first | `built` | `progression/LevelCurve.java`, `progression/StatusService.java`; `LevelCurveTest` |
| [aura.md](aura.md) | The events that pay and cost Aura | first | `built` for the perfect day, the missed day and the overkill; the killing blow and streak milestones are `planned` | `habit/HabitService.java` (`rollOver`), `activity/ActivityService.java` (overkill); `OverkillIntegrationTest`; the perfect day and the missed day have no test |
| [classes.md](classes.md) | The three classes and what a class decides | first | `built` | `user/PlayerClass.java`, `user/PlayerClassController.java`, `user/RegistrationService.java`, `V2__classes_aura.sql`; `AuthFlowIntegrationTest` |
| [titles.md](titles.md) | Heroic names made from the player's record | middle | `proposed`; a stretch in `docs/PLAN.md` | none |
| [avatar.md](avatar.md) | The character that shows progress | middle | `proposed` | none |
