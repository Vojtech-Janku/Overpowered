# Day 3 -> habits, the daily reset, aura, streaks

Goal: a new player has today's habits the moment they register, checks one off with one tap, and
the server closes each local day by itself: aura for a perfect day, aura lost for a missed one.
This is story 3 (timezone-correct daily reset) and the zero-setup half of the pitch.
You write it; Claude reviews and explains. The overall plan is in [PLAN.md](PLAN.md).

Day 3 is the biggest day of the week. Steps 1 to 9 are the core; steps 10 and 11 are first on
the cut list and can move to the buffer day.

## Decide first

- [ ] **Starter packs:** three to five daily habits per class (Fighter, Sorcerer, Bard). Each
  habit is a title, an activity type and a threshold: the amount one tap logs ("run 2 km").
  The types so far are `RUN`, `CAPOEIRA`, `CELLO`, `STUDY`, `PUSHUPS` (V1 + V1.1); V4 can add more. A habit
  may be in several packs.
- [ ] **Class taglines:** one line per class, or leave them for the day-6 tone pass.
- [ ] **Template key:** `code` (recommended) or a generated `id`. Templates are a fixed list
  seeded in a migration, so by your own day-2 rule they get a `code`, and the
  `class_starter_habit` rows stay readable (`('FIGHTER', 'RUN_2KM')`). The rest of this file
  assumes `code`.
- [ ] **What completes a habit:** one activity at or above the threshold (recommended for v1),
  or the day's total for that type. The total is fairer (1 km + 1 km completes "run 2 km") but
  needs a sum over the local day's activities.
- [ ] **What a streak counts:** days with at least one habit checked off (recommended; it is the
  opposite of "missed day"), or perfect days only.
- [ ] **Aura numbers:** perfect day, missed day, overkill, each streak milestone. Placeholders
  are fine. Also: can total aura go below zero? `LevelCurve.of` treats a negative total as 0
  today, so decide whether the status shows aura as a level or as a raw number.

## Steps

1. [ ] **Merge day 2, branch for day 3.** Open the pull request for `day2_classes_xp`, get CI
   green, merge to `main`, then branch `day3_habits` off `main`. Day 2's step 9 (the race)
   stays open and can be its own small branch later. After the merge V3 is frozen: everything
   below goes in V4.
2. [ ] **V4 migration** (details below): `habit_template`, `class_starter_habit`, `user_habit`,
   `habit_instance`, the seed rows, `activity.habit_instance_id`, `xp_event.period_start` with
   its partial unique index, and a wider `source` check.
3. [ ] **Entities and repositories** in a new package `habit`: `HabitInstance` (JPA), plus the
   new `habitInstanceId` field on `Activity`. The other tables are read or written with
   `JdbcClient` only, so they need no entity.
4. [ ] **The generator:** `HabitService.generateFor(userId, today)` inserts one `OPEN` instance
   per active `user_habit` row, and does nothing when they already exist.
5. [ ] **Registration gives habits:** `RegistrationService.register` becomes `@Transactional`,
   copies the class pack into `user_habit` and calls the generator for the player's local today.
6. [ ] **One-tap completion:** `POST /api/habits/{instanceId}/complete` and
   `GET /api/habits?period=today`. The tap logs an ordinary activity with the template's type
   and threshold; it does not set the status by itself.
7. [ ] **Completion on activity insert:** inside `ActivityService.log`, after the XP is written,
   every `OPEN` instance of today with the same activity type and a threshold at or below the
   amount becomes `DONE`. This is the one place a habit is ever completed; the tap from step 6
   goes through it too.
8. [ ] **The daily reset** (story 3): `HabitService.rollOver(userId)` closes the days that
   ended and generates today; a `DailyResetJob` with `@Scheduled` calls it for every user.
9. [ ] **Tests for story 3:** a clock you can move; two players in two timezones around
   midnight; the job run twice gives one set of instances and one aura event.
10. [ ] **Streak:** the gaps-and-islands query, the streak in `GET /api/me/status` together with
    today's habits and the aura total; streak milestones in the daily close.
11. [ ] **Overkill:** an activity at twice a habit's threshold or more earns aura.
12. [ ] **Wrap up:** `./gradlew build`, push, CI green, update the `Status` line in `PLAN.md`.

## Done when

- a new player has `OPEN` habits for their local today right after registering (test)
- one tap completes a habit and the XP shows in the status; a second tap changes nothing (test)
- the clock tests around midnight in two timezones pass, including the second run of the job
- CI is green

## Not today

Guilds and raids (day 5). Any frontend beyond what you need to try the endpoints (day 6).
Switching habits on and off and the catalogue (`/api/me/habits`, `/api/habit-templates`):
`user_habit.active` exists from today, the endpoints come with the frontend. Weekly habits and
one-time quests are stretch goals.

## Rules worth remembering

- **A day is a `LocalDate` in the player's timezone**, never a UTC date:
  `LocalDate.now(clock.withZone(user.getTimezone()))`. At 23:30 UTC it is already tomorrow in
  Prague and still the afternoon in New York.
- **Idempotent means the database refuses the duplicate**, not that the code checks first. A
  `UNIQUE` key plus `INSERT ... ON CONFLICT DO NOTHING` makes a second run a no-op even when two
  runs overlap.
- **`ON CONFLICT` is SQL, not JPA.** `repository.save` cannot express it, so the generator and
  the aura events use `JdbcClient`.
- **`@Transactional` works through a proxy.** A call from one method to another in the same
  class skips it. That is why the job and the service are two beans.
- **`JdbcClient` and `Instant`:** the Postgres driver does not accept an `Instant` parameter.
  Pass `Timestamp.from(instant)` or `instant.atOffset(ZoneOffset.UTC)`. A `LocalDate` works as
  it is.

## Step 2 in detail: V4

| Table | Columns and constraints |
| --- | --- |
| `habit_template` | `code` PK, `title`, `activity_type_code` -> `activity_type`, `threshold numeric CHECK (threshold > 0)`, `frequency CHECK (frequency = 'DAILY')` |
| `class_starter_habit` | `class_code` -> `player_class`, `template_code` -> `habit_template`; `PRIMARY KEY (class_code, template_code)` |
| `user_habit` | `user_id`, `template_code`, `active boolean NOT NULL DEFAULT true`; `PRIMARY KEY (user_id, template_code)` |
| `habit_instance` | `id`, `user_id`, `template_code`, `period_start date`, `status CHECK (status IN ('OPEN', 'DONE', 'FAILED'))`, `completed_at timestamptz` (null until done); `UNIQUE (user_id, template_code, period_start)` |

Changes to existing tables:

- `player_class`: `tagline`, if you decided on taglines.
- `activity`: `habit_instance_id bigint REFERENCES habit_instance (id)`, nullable. Set only when
  the activity came from a tap.
- `xp_event`: `period_start date`, nullable. Set only on events that belong to a day rather
  than to an activity (perfect day, missed day, streak).
- `xp_event`: a **partial unique index**, the key that makes the daily close idempotent:
  ```sql
  CREATE UNIQUE INDEX xp_event_period_uq ON xp_event (user_id, source, period_start)
      WHERE period_start IS NOT NULL;
  ```
  Partial, because activity events have no `period_start` and must not be limited by it.
- `xp_event`: the `source` check from V3 allows only `ACTIVITY`, `HABIT`, `PERFECT_DAY`. Drop
  it and add a wider one. Postgres named it `xp_event_source_check`:
  ```sql
  ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
  ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
      CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL'));
  ```
  `HABIT` can go: a habit's XP is the XP of the activity that completed it, so no event ever
  has that source.

There is no `reward` column on `habit_template`, although PLAN.md lists one. The reward is the
activity's XP, derived from `activity_type_stat` as on day 2, so a second number would be a
second source of truth.

Players who registered before V4 have no `user_habit` rows. Locally `docker compose down -v` is
enough. If you want the migration to be correct for existing data anyway, end it with an
`INSERT INTO user_habit ... SELECT` that joins `app_user` to `class_starter_habit`.

## Step 3 in detail: files

Package `io.github.vojtechjanku.overpowered.habit`.

| File | Job |
| --- | --- |
| `HabitInstance.java` | entity for `habit_instance`; `periodStart` is a `LocalDate`, `status` a `String` or an `enum` with `@Enumerated(EnumType.STRING)` |
| `HabitInstanceRepository.java` | `JpaRepository`; `findByUserIdAndPeriodStart` for the list |
| `HabitService.java` | generator, tap, roll-over, streak |
| `HabitController.java` | the two endpoints |
| `DailyResetJob.java` | `@Scheduled`, loops over the users |
| `config/SchedulingConfig.java` | `@EnableScheduling`, switchable off for tests |

Hibernate runs with `ddl-auto=validate`, which checks only the columns an entity maps. A new
column without a field (`xp_event.period_start`) is fine; a field without a column is not.

## Steps 4 and 5 in detail: the generator and registration

**Generator.** One statement: `INSERT INTO habit_instance ... SELECT ... FROM user_habit WHERE
user_id = :userId AND active`, with `:today` as `period_start`, `'OPEN'` as the status and
`ON CONFLICT DO NOTHING` at the end. The method takes `today` as a parameter and does not read
the clock, so the caller decides which day it is and the method is trivial to test.

**Registration.** In this order, in one transaction:

1. save the user (as now);
2. copy the pack: `INSERT INTO user_habit (user_id, template_code) SELECT :userId, template_code
   FROM class_starter_habit WHERE class_code = :classCode`;
3. `generateFor(user.getId(), LocalDate.now(clock.withZone(timezone)))`.

`register` needs `@Transactional` now: a player without habits must not exist. The
`try`/`catch` around `saveAndFlush` can stay as it is. The duplicate username still throws, and
an exception leaving a `@Transactional` method rolls everything back.

## Steps 6 and 7 in detail: completing a habit

There is one way a habit becomes `DONE`: an activity that matches it. The tap is a shortcut that
creates such an activity. That keeps story 4 honest (no endpoint sets a status or grants XP) and
gives you one code path to test.

### Refactor `ActivityService.log` first

It takes an `ActivityRequest` today, which belongs to the controller. Split it:

- `log(long userId, ActivityRequest request)` stays for the controller and delegates;
- a second method takes plain values: `userId`, `activityTypeCode`, `amount`,
  `clientRequestId`, and a nullable `habitInstanceId`. `HabitService` calls this one.

### The match (step 7), at the end of the plain-values method

After the XP events are saved:

```sql
UPDATE habit_instance i
SET status = 'DONE', completed_at = :now
FROM habit_template t
WHERE t.code = i.template_code
  AND i.user_id = :userId
  AND i.period_start = :today
  AND i.status = 'OPEN'
  AND t.activity_type_code = :typeCode
  AND t.threshold <= :amount
```

- `:today` is the player's local date, so the service needs the player's timezone here.
- `AND i.status = 'OPEN'` is the important line: the check and the change are one statement, so
  two requests cannot both complete the same instance. It is the same idea as the raid update
  in story 2.
- One activity may complete several habits ("run 2 km" and "run 5 km" with one 6 km run). That
  is the glossary's "one activity can count towards several goals".
- A repeated `clientRequestId` returns early, before this point, so a retry never touches the
  habits again.

### The tap (step 6): `HabitService.complete(userId, instanceId)`

1. Load the instance. Not found, or it belongs to someone else: 404. Use the same answer for
   both, so the API does not reveal which ids exist.
2. Already `DONE`: return it with 200. A double tap is not an error.
3. `FAILED`, or `period_start` is not the player's local today: 409. Yesterday cannot be fixed
   afterwards.
4. Look up the template's activity type and threshold.
5. Call the plain-values `log` with the threshold as the amount, the instance id, and a
   `clientRequestId` **derived from the instance**:
   `UUID.nameUUIDFromBytes(("habit-instance:" + id).getBytes(StandardCharsets.UTF_8))`.
   The same instance always gives the same UUID, so a second tap is a repeat in the sense of
   story 1 and can never log a second activity.
6. Read the instance again and return it; step 7 has made it `DONE`.

Two taps at the very same moment are day 2's step 9 again: both pass the repeat check and the
loser hits the `UNIQUE` key. Once step 9 is in, the tap needs the same catch.

### Endpoints

- `POST /api/habits/{instanceId}/complete`: no body. 200 with the instance.
- `GET /api/habits?period=today`: the player's instances for their local today with the
  template's title, type and threshold. One join through `JdbcClient` into a response record is
  simpler than entity relations. Give `period` a default (`defaultValue = "today"`), so a
  request without it is not a 400.

## Step 8 in detail: the daily reset

### `HabitService.rollOver(long userId)`, `@Transactional`

With `today` = the player's local date and `yesterday = today.minusDays(1)`:

1. **Fail what was left open:** `UPDATE habit_instance SET status = 'FAILED' WHERE user_id =
   :userId AND status = 'OPEN' AND period_start < :today`. It uses `<`, not `= yesterday`, so
   instances left over from a longer outage are closed too.
2. **Judge yesterday.** One query gives both numbers:
   `SELECT COUNT(*) AS total, COUNT(*) FILTER (WHERE status = 'DONE') AS done FROM
   habit_instance WHERE user_id = :userId AND period_start = :yesterday`.
   - `total > 0` and `done = total`: perfect day, a positive `AURA` event.
   - `total > 0` and `done = 0`: missed day, a negative `AURA` event.
   - `total = 0` (the player registered today) or something in between: nothing.

   Insert the event with `source` (`PERFECT_DAY` or `MISSED_DAY`), `period_start = :yesterday`,
   `activity_id` null, and `ON CONFLICT DO NOTHING`. The partial unique index from V4 turns a
   second run into a no-op.
3. **Generate today:** `generateFor(userId, today)`.

Every statement can run twice without changing anything. That, and not "the job runs only
once", is what the story-3 test proves.

Known limit, fine for v1 and worth a line in the README: aura is judged for yesterday only. If
the app is down for more than a day, the days in between are failed (step 1) but get no aura
event.

### `DailyResetJob`

- `@Component` with one method: `@Scheduled(cron = "0 */15 * * * *")`. It loads all users and
  calls `habits.rollOver(user.getId())` for each one, with a `try`/`catch` per user that logs
  and carries on, so one broken player does not stop the rest.
- Why every 15 minutes and not hourly: some timezones are offset by 30 or 45 minutes (India,
  Nepal), so their midnight is not on a full UTC hour.
- Why all users each time, not only "those whose midnight has passed": the work is idempotent,
  so the simple loop is correct. Filtering by timezone is an optimisation for a user count this
  project will not see. Say so if asked.
- The job is a separate bean from the service on purpose: each `rollOver` call goes through the
  proxy and gets its own transaction.

### `SchedulingConfig`

```java
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "overpowered.scheduling.enabled", matchIfMissing = true)
class SchedulingConfig { }
```

Tests set `overpowered.scheduling.enabled=false` and call the job's method directly, so nothing
fires in the background halfway through a test.

One thing to know for the interview: with two instances of the app, both would run the job. The
database keys make that harmless; ShedLock (in the stretch list) would make it run once.

## Step 9 in detail: the clock tests

### A clock you can move

`Clock.fixed` cannot change, and the test needs "before midnight" and "after midnight" in one
test. Write a small `MutableClock extends Clock` in the test sources: it holds an `Instant`, has
a `set(Instant)` method, and implements `instant()`, `getZone()` (UTC) and `withZone()`. Register
it in a `@TestConfiguration` as a `@Bean @Primary Clock`, and import that next to
`TestcontainersConfiguration`. `@Primary` is what lets it win over the bean in `TimeConfig`.

The test class gets a Spring context of its own (its bean set differs from the other test
classes), which also means a Postgres container of its own. That costs a few seconds and is
fine.

### The scenario (story 3)

| Moment (UTC) | Prague (UTC+1) | New York (UTC-5) |
| --- | --- | --- |
| 2026-11-23 12:00, both register | Nov 23, 13:00 | Nov 23, 07:00 |
| 2026-11-23 23:30, the job runs | Nov 24, 00:30 | Nov 23, 18:30 |

After the job at 23:30, assert:

- the Prague player has `OPEN` instances for Nov 24, the Nov 23 ones are `FAILED`, and there is
  exactly one `MISSED_DAY` aura event;
- the New York player has only the Nov 23 instances, still `OPEN`, and no aura event;
- **run the job again** and assert exactly the same counts.

### Other tests worth having

- A new player has as many `OPEN` instances as their class pack has habits, dated their local
  today (register a player in `Pacific/Auckland` to make "local" visible).
- A tap completes the habit and the XP shows in the status; a second tap returns 200 and adds
  no XP; another player's instance is a 404.
- A manual activity at the threshold completes the matching habit; one below it does not.
- A perfect day: complete every habit, move the clock past local midnight, run the job, assert
  one `PERFECT_DAY` event; run it again, still one.

## Step 10 in detail: the streak (gaps and islands)

The current streak is the number of consecutive days, ending today or yesterday, on which the
player completed at least one habit. Today counts once it has a completion, but an unfinished
today does not break the streak.

The trick: number the days in order, and subtract that number from the date. Inside a run of
consecutive days both grow by one per row, so the difference is constant. A gap changes it.

| day | row number | day - row number |
| --- | --- | --- |
| Nov 18 | 1 | Nov 17 |
| Nov 19 | 2 | Nov 17 |
| Nov 21 | 3 | Nov 18 |
| Nov 22 | 4 | Nov 18 |
| Nov 23 | 5 | Nov 18 |

Group by the last column and each group is one streak ("island"):

```sql
WITH days AS (
    SELECT DISTINCT period_start AS day
    FROM habit_instance
    WHERE user_id = :userId AND status = 'DONE'
), islands AS (
    SELECT day, day - (ROW_NUMBER() OVER (ORDER BY day))::int AS island
    FROM days
)
SELECT COUNT(*) AS length, MAX(day) AS last_day
FROM islands
GROUP BY island
ORDER BY last_day DESC
LIMIT 1
```

The query returns the newest island. In Java: no row, or `last_day` before yesterday, means a
streak of 0; otherwise it is `length`. Test it by inserting `DONE` instances for chosen dates
with `JdbcClient` (a gap in the middle, an unfinished today, a streak that ended three days
ago). No HTTP is needed for that.

**Status.** `GET /api/me/status` grows by the streak, today's habits (reuse the query behind
`GET /api/habits`) and the aura total as you decided to show it.

**Milestones (cut first if short on time).** In `rollOver`, after judging yesterday: if
yesterday has a completion and the streak ending yesterday is exactly 3, 7, 14 or 30, insert an
`AURA` event with source `STREAK` and `period_start = yesterday`, again with
`ON CONFLICT DO NOTHING`.

## Step 11 in detail: overkill (cut first if short on time)

In the plain-values `log`, after the match: if the activity completed at least one instance
whose threshold is at most half the amount, save one `AURA` event with source `OVERKILL` and
the activity's id. Add `RETURNING t.threshold` to the match statement to learn what was
completed. No new key is needed: `UNIQUE (activity_id, stat)` already allows only one `AURA`
row per activity, because no activity type maps to AURA.
