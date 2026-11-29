# Day 3 -> habits, the daily reset, aura, streaks

Goal: a new player has today's habits one tap after registering, checks one off with one tap, and
the server closes each local day by itself: aura for a perfect day, aura lost for a missed one.
This is story 3 (timezone-correct daily reset) and the zero-setup half of the pitch.
You write it; Claude reviews and explains. The overall plan is in [PLAN.md](PLAN.md).

Day 3 is the biggest day of the week. Steps 1 to 10 are the core; steps 11 to 13 can move to the
buffer day, in that order. Difficulty tiers instead of `amount × xp_per_unit` were considered on
2026-11-24 and moved to the stretch list in PLAN.md.

## The model in one paragraph

Every player owns their own list of habits (`habit`). Nobody shares a habit row with anyone
else. The class starter packs (`starter_habit`) are seed data that is **copied** into `habit` when
the player picks them right after registering (the whole pack is pre-ticked, which is what
keeps setup at zero). Creating your own habit later is one more row in
`habit`. Each day the generator gives every active habit one `habit_instance` for the player's
local date, and that instance is what gets checked off, failed and counted in streaks.

| Table | What it is | Who writes it |
| --- | --- | --- |
| `starter_habit` | the class packs: class, title, activity type, threshold | seeded in V4 |
| `habit` | one player's habit: title, activity type, threshold, frequency, active | the starter pick (copy of the pack), later the player |
| `habit_instance` | one habit on one local day: `OPEN`, `DONE` or `FAILED` | the generator, the match, the daily close |

Why copy and not reference a shared template: the data is per player. A player can rename a
starter habit or change its threshold without touching anyone else, and a later migration can
rebalance the packs without rewriting existing players' habits.

## Decide first

- [ ] **Starter packs:** three to five daily habits per class (Fighter, Sorcerer, Bard). Each
  habit is a title, an activity type and a threshold: the amount one tap logs ("run 2 km").
  The types so far are `RUN`, `CAPOEIRA`, `CELLO`, `STUDY`, `PUSHUPS` (V1 + V1.1); V4 can add
  more. The same habit may appear in several packs (it is simply one row per class).
  Keep the types few and general (`READ`, `WRITE`, `DRAW`), each with a row in
  `activity_type_stat`: the habit carries the specifics ("Write a poem"). A type without a stat
  mapping is rejected by `ActivityService` as unknown.
- [ ] **Class taglines:** one line per class, or leave them for the day-6 tone pass.
- [ ] **A `'times'` unit** for yes/no habits ("write a poem": amount 1, threshold 1). Most
  starter habits are yes/no, so add it in V4: drop and re-add the unit check as in V1.1, give
  `threshold` a `DEFAULT 1`, and add `'times'` to `CAPS` in `ActivityService`.
- [ ] **Per-day caps** (story 4, needed only for step 11): the most of one activity type a player
  can log in one local day, per unit. Placeholder idea: 50 km, 480 min, 500 reps, 5 times. They
  should be **at or below** the per-activity caps from day 2 (500 km, 600 min, 1000 reps), or the
  per-activity cap never matters.
- [ ] **What completes a habit:** one activity at or above the threshold (recommended for v1),
  or the day's total for that type. The total is fairer (1 km + 1 km completes "run 2 km") but
  needs a sum over the local day's activities (the same sum the day cap in step 11 uses).
- [x] **What a streak counts:** decided 2026-11-29: **each habit has its own streak**, the
  consecutive days that habit was done.
- [ ] **Aura numbers:** perfect day, missed day, overkill, each streak milestone. Placeholders
  are fine. Also: can total aura go below zero? `LevelCurve.of` treats a negative total as 0
  today, so decide whether the status shows aura as a level or as a raw number.

## Steps

1. [x] **Merge day 2, branch for day 3.** Open the pull request for `day2_classes_xp`, get CI
   green, merge to `main`, then branch `day3_habits` off `main`. Day 2's step 9 (the race)
   stays open and can be its own small branch later. After the merge V3 is frozen: everything
   below goes in V4.
2. [x] **V4 migration** (details below): `starter_habit` with the seed rows, `habit`,
   `habit_instance`, `activity.habit_instance_id`, `xp_event.period_start` with its partial
   unique index, and a wider `source` check.
3. [x] **Entities and repositories** in a new package `habit`: `Habit` and `HabitInstance`
   (JPA), plus the new `habitInstanceId` field on `Activity`. `starter_habit` is only ever
   copied with one SQL statement, so it needs no entity.
4. [x] **The generator:** `HabitService.generateFor(userId, today)` inserts one `OPEN` instance
   per active habit, and does nothing when they already exist.
5. [x] **Picking starter habits:** registration stays as it is. `GET /api/me/starter-habits`
   shows the pack of the player's class; `POST /api/me/starter-habits` copies the chosen ones
   into `habit` and calls the generator for the player's local today.
6. [x] **Refactor `ActivityService.log`:** a plain-values method the habit code can call.
7. [x] **One-tap completion:** `POST /api/habits/{instanceId}/complete` and
   `GET /api/habits?period=today`. The tap logs an ordinary activity with the habit's type and
   threshold; it does not set the status by itself.
8. [x] **Completion on activity insert:** inside `ActivityService.log`, after the XP is written,
   every `OPEN` instance of today with the same activity type and a threshold at or below the
   amount becomes `DONE`. This is the one place a habit is ever completed; the tap from step 7
   goes through it too.
9. [x] **The daily reset** (story 3): `HabitService.rollOver(userId)` closes the days that
   ended and generates today; a `DailyResetJob` with `@Scheduled` calls it for every user.
10. [x] **Tests for story 3:** a clock you can move; two players in two timezones around
    midnight; the job run twice gives one set of instances and one aura event.
11. [x] **Your own habits and the per-day cap:** `POST /api/me/habits` (title, activity type,
    threshold), `GET /api/me/habits`, `PATCH /api/me/habits/{id}` (switch on or off), and the
    check of the local day's total that stops a player-made threshold from minting XP.
12. [x] **Streak, per habit:** the gaps-and-islands query partitioned by habit, the streak on
    every item of `GET /api/habits`, and today's habits in `GET /api/me/status`; streak
    milestones in the daily close (optional).
13. [x] **Overkill:** an activity at twice a habit's threshold or more earns aura.
14. [x] **Wrap up:** `./gradlew build`, push, CI green, update the `Status` line in `PLAN.md`.

## Done when

- a new player has `OPEN` habits for their local today right after picking starter habits (test)
- one tap completes a habit and the XP shows in the status; a second tap changes nothing (test)
- the clock tests around midnight in two timezones pass, including the second run of the job
- CI is green

## Not today

Guilds and raids (day 5). Any frontend beyond what you need to try the endpoints (day 6): the
"create a habit" form belongs to day 6, the endpoint behind it is step 11. Editing a habit's
title or threshold, weekly habits and one-time quests are stretch goals.

## Rules worth remembering

- **A day is a `LocalDate` in the player's timezone**, never a UTC date:
  `LocalDate.now(clock.withZone(user.getTimezone()))`. At 23:30 UTC it is already tomorrow in
  Prague and still the afternoon in New York.
- **The other way round:** the start of a local day as an `Instant` is
  `today.atStartOfDay(zone).toInstant()`. Use it for "everything logged today"; do not add
  24 hours, because a day with a daylight-saving switch has 23 or 25.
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
- **A habit is switched off, never deleted.** Its instances are the player's history and the
  streak is computed from them.

## Step 2 in detail: V4

| Table | Columns and constraints |
| --- | --- |
| `starter_habit` | `class_code` -> `player_class`, `title`, `description`, `activity_type_code` -> `activity_type`, `threshold numeric NOT NULL DEFAULT 1 CHECK (threshold > 0)`; `PRIMARY KEY (class_code, title)` |
| `habit` | `id` identity, `user_id` -> `app_user`, `title`, `description`, `activity_type_code` -> `activity_type`, `threshold numeric NOT NULL DEFAULT 1 CHECK (threshold > 0)`, `frequency varchar(8) NOT NULL DEFAULT 'DAILY' CHECK (frequency = 'DAILY')`, `active boolean NOT NULL DEFAULT true`, `created_at timestamptz` |
| `habit_instance` | `id` identity, `habit_id` -> `habit`, `user_id` -> `app_user`, `period_start date`, `status CHECK (status IN ('OPEN', 'DONE', 'FAILED'))`, `completed_at timestamptz` (null until done); `UNIQUE (habit_id, period_start)` |

Why these keys:

- `starter_habit` has no `id` and no `code`: its rows are only ever copied, never referenced, so
  no other table needs a single-column key to point at. `(class_code, title)` stops a pack from
  listing the same habit twice.
- `habit` gets a generated `id`: its rows are created at runtime (your day-2 rule).
- `habit_instance.user_id` repeats `habit.user_id` on purpose. The daily close, the streak and
  the "today" list all filter by player and day, and with the column there they need no join.
  The unique key does not need it: a habit belongs to one player, so `(habit_id, period_start)`
  is already one row per player, habit and day.
- `frequency` is in the table although only `DAILY` is allowed: weekly habits later become a
  wider check, not a new column.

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

There is no `reward` column on `habit`. The reward is the activity's XP, derived from
`activity_type_stat` as on day 2, so a second number would be a second source of truth.

Players who registered before V4 have no habits. Locally `docker compose down -v` is enough. If
you want the migration to be correct for existing data anyway, end it with an
`INSERT INTO habit ... SELECT` that joins `app_user` to `starter_habit` on the class.

## Step 3 in detail: files

Package `io.github.vojtechjanku.overpowered.habit`.

| File | Job |
| --- | --- |
| `Habit.java` | entity for `habit`; the one entity a player changes (step 11), so it gets a `setActive` |
| `HabitInstance.java` | entity for `habit_instance`; `periodStart` is a `LocalDate`, `status` a `String` or an `enum` with `@Enumerated(EnumType.STRING)` |
| `HabitRepository.java`, `HabitInstanceRepository.java` | `JpaRepository` interfaces |
| `HabitService.java` | generator, tap, roll-over, streak |
| `HabitController.java` | the endpoints |
| `DailyResetJob.java` | `@Scheduled`, loops over the users |
| `config/SchedulingConfig.java` | `@EnableScheduling`, switchable off for tests |

`habitId` and `userId` stay plain `Long`s, as on day 2, not `@ManyToOne` objects.

Hibernate runs with `ddl-auto=validate`, which checks only the columns an entity maps. A new
column without a field (`xp_event.period_start`) is fine; a field without a column is not.

## Steps 4 and 5 in detail: the generator and the starter habits

**Generator.** One statement:

```sql
INSERT INTO habit_instance (habit_id, user_id, period_start, status)
SELECT id, user_id, :today, 'OPEN'
FROM habit
WHERE user_id = :userId AND active
ON CONFLICT DO NOTHING
```

The method takes `today` as a parameter and does not read the clock, so the caller decides which
day it is and the method is trivial to test.

**Starter habits.** Registration does not change: a new player starts with no habits and
picks them on the next screen. The client shows the pack with every habit ticked, so a player
who just presses "Start" gets the whole pack (zero setup), and unticking or adding their own
(step 11) is optional.

- `GET /api/me/starter-habits`: the pack of the player's class (title, description, activity
  type, threshold).
- `POST /api/me/starter-habits` with `{"titles": ["...", "..."]}` (`@NotEmpty`), in one
  transaction:
  1. load the player (`AppUserPrincipal` carries only the id) for the class and the timezone;
  2. copy the chosen rows:
     ```sql
     INSERT INTO habit (user_id, title, description, activity_type_code, threshold, created_at)
     SELECT :userId, title, description, activity_type_code, threshold, :now
     FROM starter_habit
     WHERE class_code = :classCode AND title IN (:titles)
     ON CONFLICT DO NOTHING
     ```
     `JdbcClient` expands a `List` for `IN (:titles)`;
  3. `generateFor(userId, LocalDate.now(clock.withZone(timezone)))`.

  A title that is not in the pack: 400. Check it before the insert (count the matching
  `starter_habit` rows), because with `ON CONFLICT` a smaller `.update()` count can also mean
  "already added". 200 with the player's habits.
- Only the player's own class is offered: that keeps the class choice meaningful.
- Duplicates: add `UNIQUE (user_id, title)` to `habit` in V4 (still allowed, V4 is not on
  `main`). Without it a second pick doubles the habit and its XP. It also applies to the
  player's own habits in step 11: a taken title there is a 409.

## Step 6 in detail: the refactor

### Split `log` in two

`ActivityService.log` takes an `ActivityRequest` today, which belongs to the controller (the
service imports it from `ActivityController`, the wrong direction). Split it:

- `log(long userId, ActivityRequest request)` stays for the controller and delegates;
- a second method takes plain values: `userId`, `activityTypeCode`, `amount`,
  `clientRequestId`, and a nullable `habitInstanceId`. `HabitService` calls this one, and steps
  8, 11 and 13 add to it.

## Steps 7 and 8 in detail: completing a habit

There is one way a habit becomes `DONE`: an activity that matches it. The tap is a shortcut that
creates such an activity. That keeps story 4 honest (no endpoint sets a status or grants XP) and
gives you one code path to test.

### The match (step 8), at the end of the plain-values method

After the XP events are saved:

```sql
UPDATE habit_instance i
SET status = 'DONE', completed_at = :now
FROM habit h
WHERE h.id = i.habit_id
  AND i.user_id = :userId
  AND i.period_start = :today
  AND i.status = 'OPEN'
  AND h.activity_type_code = :typeCode
  AND h.threshold <= :amount
```

- `:today` is the player's local date.
- `AND i.status = 'OPEN'` is the important line: the check and the change are one statement, so
  two requests cannot both complete the same instance. It is the same idea as the raid update
  in story 2.
- One activity may complete several habits ("run 2 km" and "run 5 km" with one 6 km run). That
  is the glossary's "one activity can count towards several goals".
- A repeated `clientRequestId` returns early, before this point, so a retry never touches the
  habits again.

### The tap (step 7): `HabitService.complete(userId, instanceId)`

1. Load the instance. Not found, or it belongs to someone else: 404. Use the same answer for
   both, so the API does not reveal which ids exist.
2. Already `DONE`: return it with 200. A double tap is not an error.
3. `FAILED`, or `period_start` is not the player's local today: 409. Yesterday cannot be fixed
   afterwards.
4. Load the habit for its activity type and threshold.
5. Call the plain-values `log` with the threshold as the amount, the instance id, and a
   `clientRequestId` **derived from the instance**:
   `UUID.nameUUIDFromBytes(("habit-instance:" + id).getBytes(StandardCharsets.UTF_8))`.
   The same instance always gives the same UUID, so a second tap is a repeat in the sense of
   story 1 and can never log a second activity.
6. Read the instance again and return it; step 8 has made it `DONE`.

Once the day cap exists (step 11): if it is already used up by manual activities, the tap gets
the cap's 400. That is
correct: the player has already done more than the habit asks, and the match completed the
habit at the time if the amounts were large enough.

Two taps at the very same moment are day 2's step 9 again: both pass the repeat check and the
loser hits the `UNIQUE` key. Once step 9 is in, the tap needs the same catch.

### Endpoints

- `POST /api/habits/{instanceId}/complete`: no body. 200 with the instance.
- `GET /api/habits?period=today`: the player's instances for their local today with the
  habit's title, type and threshold. One join through `JdbcClient` into a response record is
  simpler than entity relations. Give `period` a default (`defaultValue = "today"`), so a
  request without it is not a 400.

## Step 9 in detail: the daily reset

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

## Step 10 in detail: the clock tests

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
- The day cap (step 11): two activities that together pass it, the second is a 400; with the clock moved
  past the player's local midnight, the same activity is accepted again.
- A perfect day: complete every habit, move the clock past local midnight, run the job, assert
  one `PERFECT_DAY` event; run it again, still one.

## Step 11 in detail: your own habits and the per-day cap

- `POST /api/me/habits`: body `title` (`@NotBlank @Size(max = 100)`), `activityTypeCode`,
  `threshold` (`@Positive`). Unknown type: 400. A threshold above the type's day cap: 400 (see
  below). Save the `Habit`, then call `generateFor(userId, today)` in the same transaction, so
  the new habit is on today's list straight away. 201 with the habit.
- `GET /api/me/habits`: all the player's habits, active or not.
- `PATCH /api/me/habits/{id}` with `{"active": false}`: not found or another player's: 404.
  Switching off leaves today's `OPEN` instance alone (decide whether it should count against a
  perfect day; the simplest answer is that it still counts today and is gone from tomorrow).

`frequency` is not in the request: v1 knows only `DAILY`, and the column default fills it in.
`threshold` may be left out for a yes/no habit; the column default makes it 1.

### The per-day cap

Why it comes with step 11: the tap logs the habit's threshold as the amount, and from this step
the player chooses the threshold. Until then every threshold is a seeded value. Without a daily
limit, a habit "run 500 km" tapped once a day mints 5,000 VIT a day from the sofa. A per-day cap closes that for taps and manual activities alike,
and it is the "per day" half of story 4 that PLAN.md has promised since the start.

In the plain-values method, after the repeat check and the per-activity cap, before the insert:

1. The player's local day as instants: `start = today.atStartOfDay(zone).toInstant()`, `end` the
   same for `today.plusDays(1)`. The timezone is already loaded for the match in step 8.
2. What is already logged today:
   ```sql
   SELECT COALESCE(SUM(amount), 0)
   FROM activity
   WHERE user_id = :userId AND activity_type_code = :type
     AND created_at >= :start AND created_at < :end
   ```
3. If that plus the new amount is above the day cap for the unit: 400, with a message in the
   same style as the per-activity one ("At most 50 km per day").

Order matters: the repeat check stays **first**. A retry of an activity that was accepted must
return the original even if the day is full by now.

**The race, for the interview.** Two requests at the same moment can both read the same sum and
both pass, so the cap can be overshot once. The fix is one line at the start of the method:
`SELECT id FROM app_user WHERE id = :userId FOR UPDATE`. It locks the player's row until the
transaction ends, so one player's activities are logged one at a time, while other players are
not slowed down. Whether to add it now or just explain it is your call; a test for it needs
threads, like day 2's step 9.

**Habit thresholds.** A habit whose threshold is above the day cap could never be completed.
`POST /api/me/habits` rejects such a habit with a 400; the starter packs must respect it too (a
test that checks every `starter_habit` row against the caps is cheap).

## Step 12 in detail: the streak (gaps and islands)

Each habit has its own streak: the number of consecutive days, ending today or yesterday, on
which that habit was `DONE`. Today counts once it is done, but an unfinished today does not
break the streak. The query below is the single-streak version; the code
(`HabitService.STREAKS`) adds `PARTITION BY habit_id` to the row number and groups by
`habit_id, island`, so every habit gets its own islands in one query.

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

**Milestones (cut first if short on time).** In `rollOver`, after judging yesterday: for each
habit whose streak ending yesterday is exactly 3, 7, 14 or 30, insert an `AURA` event with
source `STREAK` and `period_start = yesterday`, again with `ON CONFLICT DO NOTHING`. With
per-habit streaks this needs a schema change first: the unique index
`(user_id, source, period_start)` allows one `STREAK` event per player per day, so two habits
reaching a milestone on the same day would collide and the second would be skipped silently.
Either add a nullable `xp_event.habit_id` and put it in the index (V4 is not on `main` yet, so
it may still change), or pay one event per day for the longest milestone reached.

## Step 13 in detail: overkill (cut first if short on time)

In the plain-values `log`, after the match: if the activity completed at least one instance
whose threshold is at most half the amount, save one `AURA` event with source `OVERKILL` and
the activity's id. Add `RETURNING h.threshold` to the match statement to learn what was
completed. No new key is needed: `UNIQUE (activity_id, stat)` already allows only one `AURA`
row per activity, because no activity type maps to AURA.
