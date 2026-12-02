# Habits -> the goals a player works on, and the daily machinery around them

In the owner's glossary a habit is a recurring goal and a quest is a one-time goal. This folder
holds both, and the job that turns one day into the next.

This is the folder's catalogue. Status and code locations are written here and nowhere else.
The labels are explained in [the spec's README](../README.md).

| File | What it specifies | Stage | Status | Code and tests |
| --- | --- | --- | --- | --- |
| [daily_habits.md](daily_habits.md) | A habit, today's list, the tap, checking off by logging, switching off | first | `built` | `habit/HabitService.java`, `habit/HabitController.java`, `activity/ActivityService.java` (matching), `V4__habits.sql`; `HabitFlowIntegrationTest` |
| [starter_habits.md](starter_habits.md) | The pack of each class, and choosing from it | first | `built`; no screen yet | `habit/HabitService.java`, `V4__habits.sql`; `HabitFlowIntegrationTest` |
| [own_habits.md](own_habits.md) | Creating a habit of one's own | first | `built`; no screen yet | `habit/HabitService.java`; `OwnHabitsIntegrationTest` |
| [daily_reset.md](daily_reset.md) | Closing yesterday and opening today | first | `built`; not tested | `habit/DailyResetJob.java`, `habit/HabitService.java` (`rollOver`), `config/SchedulingConfig.java`; no test |
| [streaks.md](streaks.md) | Days in a row per habit | first | `built`; milestones are `planned` | `habit/HabitService.java` (the streak query); `StreakIntegrationTest` |
| [weekly_habits.md](weekly_habits.md) | Habits with a weekly target | middle | `proposed`; a stretch in `docs/PLAN.md` | none |
| [quests.md](quests.md) | One-time goals | middle | `proposed`; a stretch in `docs/PLAN.md` | none |

## Found while writing the spec

Read from the code on 2026-12-02. None of these is covered by a test. Each is described in the
edge cases of the file named.

- A tap can check off a second habit of the same type and pay an overkill
  ([daily_habits.md](daily_habits.md), [aura](../progression/aura.md)).
- A push-up habit can be created that can never be done ([own_habits.md](own_habits.md)).
- A habit that was switched off still counts for today's perfect day
  ([aura](../progression/aura.md)).
- For up to 15 minutes after local midnight the list is empty
  ([daily_reset.md](daily_reset.md)).
