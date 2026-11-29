# Day 3 walkthrough -> habits (steps 2 to 13)

Read this with the code open. Every "why" here is a question an interviewer could ask. This
covers the schema, the entities, the generator, the starter-habit pick, completing a habit and
the daily reset; later steps get added as they are done.

## 1. The model: three tables

| Table | What it is | Who writes it |
| --- | --- | --- |
| `starter_habit` | the class packs: class, title, activity type, threshold | seeded in V4, never changed by the app |
| `habit` | one player's habit | the starter pick (a copy of the pack), later the player |
| `habit_instance` | one habit on one local day: `OPEN`, `DONE` or `FAILED` | the generator, later the match and the daily close |

- **The pack is copied, not shared.** Each player owns their own `habit` rows. Rebalancing a
  pack in a later migration then changes only what new players get, never someone's existing
  habits. A shared catalogue with a link table was the alternative; it makes "edit my habit"
  either impossible or a copy anyway.
- **The threshold is the amount of the activity type's unit that counts as done**, and the
  amount one tap logs. A yes/no habit ("write a poem") is amount 1 of the unit `times`. The XP
  stays `amount × xp_per_unit` from `activity_type_stat`, so a habit has no reward column: a
  second number would be a second source of truth.
- **An instance per day, not a "done today" flag on the habit.** The history is the instances:
  streaks, missed days and the daily close all count rows. A flag would be overwritten every
  day and lose that.

## 2. V4 migration: `V4__habits.sql`

- **`starter_habit` has `PRIMARY KEY (class_code, title)`, no `id`.** Its rows are only ever
  copied, never referenced by another table, so nothing needs a single-column key. The key also
  stops a pack from listing the same habit twice.
- **`habit` gets a generated `id`** (created at runtime, the day-2 rule) and
  **`UNIQUE (user_id, title)`**: picking the same starter habit twice must not double the habit
  and its XP. It also applies to the player's own habits later.
- **`habit_instance.user_id` repeats `habit.user_id` on purpose.** The daily close, the streak
  and the "today" list all filter by player and day; with the column there they need no join.
  It is a deliberate denormalisation: the value never changes, so it can't drift.
- **`UNIQUE (habit_id, period_start)`** is one instance per habit per local day. It is what
  makes the generator safe to run any number of times (section 4).
- **`CHECK ((status = 'DONE') = (completed_at IS NOT NULL))`**: a completion time exactly when
  the instance is done. Both sides are booleans, so the check says they are equal.
- **`frequency` exists although only `DAILY` is allowed**: weekly habits later become a wider
  check, not a new column.
- **`threshold ... DEFAULT 1`** and the `times` unit: most starter habits are yes/no.
- **`xp_event.period_start`** is the local day an event judges (a perfect day, a missed day). It
  is not the same as `created_at`: the close for Monday runs on Tuesday, in the player's
  timezone, possibly days later after an outage. `created_at` says when the row was written;
  `period_start` says which day it is about.
- **The partial unique index** `(user_id, source, period_start) WHERE period_start IS NOT NULL`
  makes the daily close idempotent: one perfect-day event per player per day. Partial, because
  activity events have no `period_start` and must not be limited by it.
- **`xp_event_cause_check`**: every event has a cause, an activity or a day.
- **Changing a `CHECK`** means dropping and re-adding it; Postgres named the inline one
  `<table>_<column>_check`. Same for the widened `source` list.
- **Widening `varchar(16)` to `varchar(32)`** for activity type codes: the foreign key columns
  must be widened with the key they point at, including the new ones in V4. The first build
  failed on exactly that (`value too long for type character varying(16)`).

**When a migration may still change:** until it is merged to `main` (CLAUDE.md). V4 was pushed
to the feature branch and then edited; that is fine because CI builds from an empty database
and nobody else has applied it. A local database that ran an older V4 fails on startup with a
checksum mismatch; `docker compose down -v` resets it. Once on `main`, a fix is a new migration.

## 3. Entities: `habit/Habit.java`, `habit/HabitInstance.java`

- Java types follow the column types: `numeric` → `BigDecimal`, `timestamptz` → `Instant`,
  `date` → `LocalDate`.
- **`boolean active`, not `Boolean`.** The column is `NOT NULL`; the primitive can't be `null`,
  so the mistake can't reach the insert.
- **The constructor sets every column, including those with a SQL default.** JPA inserts every
  mapped field, so a `null` field overrides the default instead of using it.
- **`protected` no-arg constructor**: JPA needs one to build entities from rows; `protected`
  keeps application code from creating half-empty objects.
- **`userId` and `habitId` are plain `Long`s**, not `@ManyToOne`: nothing here needs to load the
  related object, and it avoids lazy-loading surprises.
- **`ddl-auto: validate`** checks at startup that every mapped field has a column of a
  compatible type. It does not check nullability, lengths or constraints.
- **Derived queries are checked at startup too.** `findByHabitIdAndDate` compiled, but the app
  did not start: `No property 'date' found for type 'HabitInstance'`. Spring Data builds the
  query from the method name, so the name must use the field names (`periodStart`).

## 4. The generator: `HabitService.generateFor(userId, today)`

```sql
INSERT INTO habit_instance (habit_id, user_id, period_start, status)
SELECT id, user_id, :today, 'OPEN'
FROM habit
WHERE user_id = :userId AND active
ON CONFLICT DO NOTHING
```

- **One statement, idempotent.** The unique key `(habit_id, period_start)` decides; `ON CONFLICT
  DO NOTHING` skips what exists. Run twice, or by two callers at the same moment, it gives one
  set of instances.
- **Why not check-then-insert in Java** (the first version: find, and save if missing)? Two
  callers (the midnight job and a request) can both see "missing" before either inserts; the
  second insert then breaks the unique key and throws. Ways to keep a loop safe, and their cost:
  - catch the duplicate: in Postgres a failed statement aborts the whole transaction, so each
    insert would need its own transaction (`REQUIRES_NEW` in another bean);
  - lock the player's row first (`SELECT ... FOR UPDATE` / `@Lock(PESSIMISTIC_WRITE)`): correct,
    but a lock plus a query per habit;
  - a native `@Query` with `ON CONFLICT`: the same SQL in a different place (JPQL has no
    `ON CONFLICT`).
- **`today` is a parameter.** The method does not read the clock: "today" is the player's local
  date, which only the caller knows (`LocalDate.now(clock.withZone(user.getTimezone()))`). It
  also makes the method trivial to test with any date.
- Only active habits get instances; switching a habit off stops tomorrow's instance.

### `JdbcClient` in one paragraph

`jdbc.sql(...)` and `.param(name, value)` only build the statement; nothing reaches the database
until a terminal method: `.query(X.class).list()` / `.single()` / `.optional()` for rows, and
`.update()` for `INSERT`/`UPDATE`/`DELETE`, which returns the number of rows changed. Without
it, the code compiles and silently does nothing. One `.param` per name. A `List` parameter
expands for `IN (:titles)`; never build that string by hand (SQL injection). The Postgres driver
can't bind an `Instant` (`Can't infer the SQL type ... java.time.Instant`), so pass
`instant.atOffset(ZoneOffset.UTC)`, an `OffsetDateTime`; JPA entities don't have this problem
because Hibernate converts for you. `.query(Record.class)` maps columns to record components by
name (`activity_type_code` → `activityTypeCode`).

## 5. Picking starter habits: `GET` / `POST /api/me/starter-habits`

Registration does not create habits. The next screen shows the class pack with every habit
ticked; pressing "Start" picks them all (zero setup), unticking or adding your own is optional.

- **Why a separate step instead of picks inside the register request:** registration stays one
  job, and the same endpoint works later ("add more suggestions"). A player with no habits is a
  normal state now.
- **`POST`** in one `@Transactional` method, `addStarterHabits(userId, titles)`:
  1. `checkTitlesInPack`: select the picked titles that exist in the player's pack, and any
     title not among them → 400 that names the unknown ones (`"Not a starter habit of your
     class: [Teleport]"`). Comparing titles instead of counts also handles a title sent twice;
  2. `INSERT INTO habit ... SELECT ... FROM starter_habit JOIN app_user ... WHERE usr.id =
     :userId AND sh.title IN (:titles) ON CONFLICT DO NOTHING`: one statement copies exactly the
     picks of the player's own class, and skips habits they already have;
  3. `generateFor(userId, the player's local today)`, so the new habits are on today's list.
- **Check first, then insert, is safe here** (unlike the generator): starter habits are fixed
  seed data, nothing can add or remove one between the check and the insert. The check must come
  before the insert, because with `ON CONFLICT` a smaller `.update()` count can also mean
  "already had it".
- **Only the player's own class is offered**: the join on `class_code` enforces it in SQL, so a
  Bard posting a Fighter title gets a 400.
- **`AppUserPrincipal` carries only the id**, so the service loads the `AppUser` for the
  timezone. `findById(...).orElseThrow()`: a logged-in user always exists, so an empty result is
  a bug and a 500 is right. With a supplier, `orElseThrow(() -> new ResponseStatusException(
  NOT_FOUND, ...))` is for "not found" the client caused, like an id from the URL.
- **Spring's `@Transactional`** (`org.springframework.transaction.annotation`), not
  `jakarta.transaction.Transactional`: both work, Spring's has `readOnly`, `propagation`,
  `rollbackFor`, and it is what the rest of the project uses.
- The `POST` returns the player's habits, not the pack: the client needs what it now has.

## 6. Controllers: mistakes Spring catches, and ones it doesn't

- **Two methods on the same method and path** (`@PostMapping("/api/me/habits")` twice) stop the
  app from starting: `Ambiguous mapping`. Every integration test fails with it.
- **A path in a method annotation is relative to the class's `@RequestMapping`**; without one,
  `@PatchMapping("/{id}")` maps to `/{id}` at the root.
- **A simple parameter without an annotation is a `@RequestParam`.** `tap(Long instanceId)`
  reads `?instanceId=`, not the path; the path needs `@PathVariable`.
- **Never take the user id from the request.** `getActive(Long userId)` let anyone read anyone's
  habits via `?userId=`. The id comes from the session: `@AuthenticationPrincipal
  AppUserPrincipal me`. `@AuthenticationPrincipal` only works on controller methods; services
  take a plain `Long userId`.
- **Changing an entity outside a transaction does nothing.** `findById` in a controller returns a
  detached entity, so `setActive` on it is never written. Put it in a `@Transactional` service
  method (dirty checking writes it on commit).

## 7. The refactor: `ActivityService.log` with plain values (step 6)

- **`log(userId, activityTypeCode, amount, clientRequestId, habitInstanceId)`** replaced the
  version that took the controller's `ActivityRequest`. The controller unpacks its request
  record; the tap in `HabitService` calls the same method with the habit's values.
- **Why:** dependencies point one way, controller → service → repository. A service that imports
  a controller's record (or, worse, injects a controller) depends on the web layer, and can't be
  reused by code that has no HTTP request, like the tap or the scheduled job. The IDE's
  auto-import once added an `ActivityController` field to `HabitService`; it compiled, and was
  still wrong.
- **`Activity.habitInstanceId`** (nullable, `activity.habit_instance_id` in V4) records which
  instance a tap logged the activity for. It is a trace for the history, not how completion
  works: completion is the match in section 8.

## 8. Completing a habit: the match and the tap (steps 7 and 8)

There is one way a habit becomes `DONE`: an activity that matches it. The tap is a shortcut that
logs such an activity. No endpoint sets a status or grants XP directly, and there is one code
path to test.

**The match**, `completeMatchingHabits`, at the end of `log`:

```sql
UPDATE habit_instance i
SET status = 'DONE', completed_at = :now
FROM habit h
WHERE h.id = i.habit_id
  AND i.user_id = :userId AND i.period_start = :today AND i.status = 'OPEN'
  AND h.activity_type_code = :typeCode AND h.threshold <= :amount
```

- **`AND i.status = 'OPEN'` makes it race-free.** The check and the change are one statement, so
  two requests can't both complete the same instance, and `completed_at` is set once.
- `UPDATE ... FROM` is Postgres's join in an update. One activity may complete several habits
  ("run 2 km" and "run 5 km" with one 6 km run).
- It runs inside `log`'s transaction, after the XP is saved, so the activity, its XP and the
  completion commit or roll back together. A repeated `clientRequestId` returns before it.

**The tap**, `HabitService.complete(userId, instanceId)`:

1. Load the instance; not found **or someone else's** → the same 404, so the API doesn't reveal
   which ids exist.
2. `DONE` → return it with 200; a double tap is not an error.
3. `FAILED`, or not the player's local today → 409; yesterday can't be fixed afterwards.
4. Call `log` with the habit's type, its threshold as the amount, and a `clientRequestId`
   **derived from the instance**:
   `UUID.nameUUIDFromBytes(("habit-instance:" + id).getBytes(UTF_8))`. Same instance, same UUID,
   so a second tap is a repeat in the story-1 sense and can never log a second activity. A random
   UUID from the client would let a client that retries with a new UUID log twice.
5. Read the instance again with SQL (`view(...)`, with its streak since step 12) and return it.

- **Why read the status again with `JdbcClient`:** the `HabitInstance` entity was loaded by JPA
  in step 1 and sits in the persistence context. The match changed the row with SQL, behind
  Hibernate's back, so the entity still says `OPEN`. Returning `instance.getStatus()` would
  return a stale value. Either re-read with SQL (`view(...)` does) or
  `entityManager.refresh(instance)`.
- **One transaction for the whole tap:** `complete` is `@Transactional`, and `log`'s
  `@Transactional` has the default propagation `REQUIRED`, so it joins the outer transaction
  instead of starting its own.
- **`GET /api/habits`**: today's instances joined with their habit, mapped by `JdbcClient` into
  the `TodayHabit` record. Simpler than entity relations for a read-only list.
- **A Spring lesson:** `@RequestParam(defaultValue = ...)` on a method doesn't compile; it
  belongs on a parameter. The `period` parameter was dropped instead, because today is the only
  period.

## 9. The daily reset: `HabitService.rollOver(userId)` (step 9)

With `today` the player's local date and `yesterday = today.minusDays(1)`, in one transaction:

1. **Fail what was left open:** `UPDATE habit_instance SET status = 'FAILED' WHERE user_id =
   :userId AND status = 'OPEN' AND period_start < :today`. `<`, not `= :yesterday`, so instances
   left over from an outage are closed too.
2. **Judge yesterday** with one query:
   `SELECT COUNT(*) AS total, COUNT(*) FILTER (WHERE status = 'DONE') AS done ...`,
   mapped into `record DayResult(int total, int done)`.
   - `total > 0` and `done == total` → perfect day, `+PERFECT_DAY_AURA`, source `PERFECT_DAY`;
   - `total > 0` and `done == 0` → missed day, `MISSED_DAY_AURA` (negative), source `MISSED_DAY`;
   - no instances (a new player) or a partial day → nothing.
3. **Generate today:** `generateFor(userId, today)`.

- **The order: close the day, judge it, open the next.** Yesterday's `FAILED` rows count in
  `total`, so a day with nothing done is a missed day, not an empty one.
- **The aura event has no `activity_id`.** Its cause is a day, not an activity. V4's
  `xp_event_cause_check` requires one of the two; `period_start = :yesterday` is the cause.
- **`ON CONFLICT DO NOTHING` plus the partial unique index `(user_id, source, period_start)`**
  make a second run a no-op: one perfect day per player per day, however often the job runs.
  Every statement in `rollOver` is idempotent; that, not "the job runs once", is the guarantee.
- **`.query(Integer.class)` maps exactly one column.** Two columns into it throws `Incorrect
  column count: expected 1, actual 2`; more than one column needs a record.
- **The aura amounts are constants** (`private static final int`, not `Integer`: a constant
  needs no object). Their values are still a placeholder decision.
- **Review lessons:** the first version compiled and was wrong three ways: an `:yesterday` with
  no `.param` (fails at runtime, only when the branch runs), two `if` branches with the same
  condition (a missed day paid the perfect-day reward), and a copy-pasted `source`. A passing
  build only proves it compiles; the step 10 clock tests are what prove `rollOver`.
- **Known limit (README):** aura is judged for yesterday only; after an outage of more than a
  day, the days in between are failed but get no aura event.

## 10. Spring: beans, scheduling, proxies, logging

**`@Component`, and how the job gets created**

- At startup, `@SpringBootApplication` **scans** its package and everything below it for classes
  annotated `@Component`. Spring calls each one's constructor once (singleton by default) and
  **injects** the constructor's parameters from other beans: `DailyResetJob` gets the same
  `HabitService` instance the controller uses.
- `@Service`, `@Repository`, `@Controller`/`@RestController` and `@Configuration` are all
  `@Component` with a role. `@Repository` also translates database exceptions; `@Service` is
  only a label. The job is none of those, so plain `@Component`.
- Forget the annotation and there's no error: the class just never becomes an object.

**How `@Scheduled` runs**

1. `@EnableScheduling` (on `SchedulingConfig`) registers `ScheduledAnnotationBeanPostProcessor`.
2. A bean post-processor sees every bean right after it's created; this one finds methods with
   `@Scheduled` and registers them with a `TaskScheduler`, a thread pool Boot auto-configures
   with **one thread** by default. A run that takes too long delays the next one; runs never
   overlap on one instance.
3. Spring cron has **six fields**, seconds first: `0 */15 * * * *` is second 0 of every 15th
   minute. Unix cron has five. It fires at :00, :15, :30, :45, not at startup.

- **Every 15 minutes, not hourly:** some timezones are offset by 30 or 45 minutes (India, Nepal),
  so their midnight isn't on a full UTC hour.
- **All users every time**, not only those whose midnight passed: the work is idempotent, so the
  simple loop is correct; filtering by timezone is an optimisation this user count doesn't need.
- **The on/off switch:** `@ConditionalOnProperty(name = "overpowered.scheduling.enabled",
  matchIfMissing = true)`. With the property `false` the config class isn't loaded, so there is
  no post-processor and nothing fires; missing means on. Tests turn it off and call the job's
  method directly, so nothing runs in the background mid-test. Set it with
  `@SpringBootTest(properties = ...)`, not a `src/test/resources/application.yaml`: a test file
  with the same name hides the main one entirely.
- **Two app instances would both run the job.** The database keys make that harmless; ShedLock
  (stretch list) would make it run once.

**Why `@Transactional` on `rollOver` works: the proxy**

- What Spring injects as `habitService` is a **proxy** around your object. A call through it
  starts a transaction, runs the method, and commits, or rolls back on a runtime exception.
- The job calls `rollOver` once per user through the proxy, so each user gets their own
  transaction. One broken user rolls back alone; the `catch` logs it and the loop goes on.
- **Self-invocation trap:** a call on `this` inside the bean skips the proxy, so its
  `@Transactional` is ignored. That's why the job is a separate bean and not a method on
  `HabitService`.

**Logging: SLF4J**

- `private static final Logger log = LoggerFactory.getLogger(DailyResetJob.class);` from
  `org.slf4j`. SLF4J (Simple Logging Facade for Java) is the API; Logback is the implementation
  behind it, both brought by `spring-boot-starter-logging` with every Boot starter. You code
  against the facade, so the backend can change without touching classes (the JDBC-interfaces
  idea). When the IDE offers several `Logger`s, pick `org.slf4j.Logger`.
- `log.error("Daily reset failed for user {}", id, e)`: `{}` placeholders are filled only if the
  level is on (no string building for nothing), and an exception as the last argument prints its
  stack trace.
- **Never an empty `catch`** in a job: a broken `rollOver` would fail silently every 15 minutes.

## 11. SQL in the services

- **SQL as text blocks with `JdbcClient` is normal Spring.** It's used here where JPA is a poor
  fit: set-based statements like `INSERT ... SELECT ... ON CONFLICT`, a bulk `UPDATE ... FROM`,
  `COUNT(*) FILTER`. JPA is good at load an entity, change it, save it (`Habit`, `Activity`);
  JPQL has no `ON CONFLICT`. Using both in one project is common.
- **Where it lives is the fair question.** The textbook split: services hold the rules (what is
  a perfect day), repositories hold the data access (the SQL). Alternatives: `@Query(nativeQuery
  = true)` on a Spring Data interface, a `@Repository` class wrapping `JdbcClient`, or jOOQ for
  type-checked SQL. For a project this size, SQL in the service is defensible; moving it into a
  `HabitJdbcRepository` is a clean wrap-up refactor.
- Always named parameters (`:userId` + `.param`), never string concatenation: SQL injection.

## 12. Your own habits and the day cap (step 11)

- **`POST /api/me/habits`**: an unknown type or a threshold above the type's day cap is a 400
  (such a habit could never be completed, and a tap a day would mint XP up to any amount). A
  missing threshold means 1, set in Java: the entity writes every column, so the column default
  never applies.
- **A duplicate title is a 409**: `UNIQUE (user_id, title)` fails, Spring translates the
  database error into `DataIntegrityViolationException`, the service catches it around
  `saveAndFlush`. The flush matters: it runs the insert inside the `try`. A plain `save` could
  delay it to the commit, after the `catch`.
- **`PATCH`** loads the habit, filters by owner (404 for both "not yours" and "doesn't exist"),
  and sets the field; dirty checking writes it on commit, no `save`.
- **The day cap**: the player's local day as a half-open range of instants,
  `[today.atStartOfDay(zone), today.plusDays(1).atStartOfDay(zone))`, and a `SUM` over it. The
  repeat check stays first, so a retry on a full day still returns the original.
- **The race and the lock**: two requests can both read the same sum and both pass. `SELECT id
  FROM app_user WHERE id = :userId FOR UPDATE` first locks the player's row until the
  transaction ends, so one player's logs run one at a time and others never wait. Why that row:
  locking today's activities doesn't stop new inserts (phantoms), and the first activity of the
  day has no rows to lock. `FOR UPDATE` can't go on the `SUM` itself: an aggregate has no rows
  to lock.

## 13. Per-habit streaks (step 12)

- **Gaps and islands**: within a run of consecutive days, `day - ROW_NUMBER()` is constant; a
  gap changes it. `PARTITION BY habit_id` restarts the numbering per habit, and
  `GROUP BY habit_id, island` gives each habit its runs. `HAVING MAX(day) >= :yesterday` keeps
  the live one: an open today doesn't break it, a done today adds one.
- **One `VIEW` query** joins the streaks to the instances, for today's list, the tap and the
  status, so they can't disagree.
- **`TodayHabit` is a public record of its own**, so `progression.StatusService` can use it, and
  `HabitService` no longer imports a controller's record. Status → habit → activity has no
  cycle; a cycle in constructor injection stops Spring at startup.
- **Milestones were not built.** The index `(user_id, source, period_start)` allows one `STREAK`
  event per player per day, so a second habit's milestone would be skipped silently by
  `ON CONFLICT`. The fix adds `habit_id` to the key with `NULLS NOT DISTINCT` (Postgres 15+):
  without it, the `NULL` `habit_id` of every perfect-day event would make them never conflict,
  and the daily close would lose its idempotency.

## 14. Overkill (step 13)

- The match ends in `RETURNING h.threshold`: the thresholds of exactly the rows this `UPDATE`
  changed, in the same statement, so no second query and no race. A statement that returns rows
  is read with `.query(...).list()`, not `.update()`. `RETURNING` is Postgres, not standard SQL.
- Overkill if any completed threshold × 2 ≤ the amount: one `AURA` event, source `OVERKILL`,
  with the activity's id. `UNIQUE (activity_id, stat)` keeps it to one per activity; no activity
  type pays AURA itself, so the key is free. A tap logs exactly the threshold and never overkills.
- `compareTo`, not `equals`, for `BigDecimal`: `equals` also compares the scale (`6.0` vs `6`).

## 15. Tests

Day 3 adds 41 tests in four classes, plus 3 in `ActivityFlowIntegrationTest`. The step 10 clock
tests are left as practice (one solution in commit `d3876e3`).

### `HabitFlowIntegrationTest` (16)

**Starter pick (7):**

- The pack of the player's class, and only the picked titles are copied.
- A pick gives active habits and `OPEN` instances for today.
- **Picking again changes nothing** (the unique key plus `ON CONFLICT`).
- A title from another class's pack, or an invented one, is a 400 that saves nothing.
- An empty list is a 400 (`@NotEmpty`), and both endpoints need a login.

**Today's list and the tap (9):**

- Today's list shows the picked habits as `OPEN`.
- A tap completes the habit and pays its XP (a poem: 10 INT and 5 CHA).
- **A second tap changes nothing:** still `DONE`, one activity, the XP once (the derived UUID).
- **An activity logged by hand completes the habit too**, and one of another type doesn't: the
  proof that completion is the match, not the tap.
- Another player's instance and an unknown id are both 404; the other player's stays `OPEN`.
- An instance from another day is a 409 and logs nothing (the test moves `period_start` back a
  day with SQL, as if the daily reset hadn't run).
- Both endpoints need a login.

### `OwnHabitsIntegrationTest` (11), and the day cap in `ActivityFlowIntegrationTest` (3)

- A new habit is a 201 and is on today's list; a missing threshold means 1.
- An unknown type, a threshold above the day cap (51 km), a blank or too long title, or a zero
  threshold: 400, nothing saved. 50 km is accepted: the boundary is tested from both sides.
- A duplicate title is a 409 with one habit saved.
- Switched-off habits are still listed; switching off keeps today's instance and the generator
  skips the habit on a later day; switching on brings it back.
- Another player's habit and an unknown id are both 404, and the habit stays unchanged.
- The day cap counts the whole day (30 + 21 km fails, 30 + 20 passes, the rejected one leaves no
  activity and no XP), it is per type, and a retry on a full day still returns the original.
- `amountExactlyAtTheCapIsAccepted` from day 2 logged 500 km, which the 50 km day cap now
  rejects; it logs 100 push-ups now (the per-activity cap, under the day cap). A new rule can
  break an old test without either being wrong: adjust the test so it still tests its own rule.

### `StreakIntegrationTest` (8)

- No completions: 0. Three days ending yesterday with today open: 3. Today done: +1, in both the
  tap's response and the list. A gap: only the run after it. A run that ended before yesterday:
  0. Two habits: two streaks. Another player's days don't count. The status shows the same list.
- **The past is written straight into `habit_instance` with SQL**, relative to today. No clock
  has to move, and each case is three lines.

### `OverkillIntegrationTest` (6)

- 2× the threshold earns aura; 5.99 km on a 3 km habit completes it but earns none (the boundary).
- One activity overkilling two habits pays once.
- A habit already done earlier the same day can't be overkilled later (only rows the `UPDATE`
  changed are returned).
- No habit, no aura; a tap never overkills.

### How the tests are built

- **Red first:** for the steps you finished yourself, the test was written before the code and
  failed for the right reason (`expected 3 but was 0`, a 500 instead of a 409). A test you never
  saw fail might not test anything.
- **They count rows in the database, not just the response.** The JSON says what the API claims;
  the counts say what was saved. That matters most for "changes nothing" and "saves nothing".
- Every test registers its own player (`newPlayer()`), because all test classes share one
  database; tests never depend on each other's rows.
- `GET /api/me` doesn't return the id, so the test stores the username in the test session and
  looks the id up with `JdbcClient`. Only the test reads that attribute.
- **Check a test can fail:** comment out the call to `completeMatchingHabits` and three tests
  must go red. A test that stays green then proves nothing.

- **They test through HTTP** (`MockMvc`) with a real Postgres: the security filter, validation,
  JSON, the transaction and the SQL are all in the path. Slower than unit tests, but a mock of
  `JdbcClient` couldn't tell whether the SQL is right, which is where most of day 3's bugs were.

**Debugging lesson:** when 21 of 33 tests fail at once, it is one startup error, not 21 bugs.
The Gradle console hides the cause; the reports have it:

```bash
grep -rhE "Caused by:|ERROR:" build/test-results/test/*.xml | sort | uniq -c | sort -rn | head
```

## 16. Across the day: status codes, rollback, indexes

**Which status code, and why**

| Code | When | Examples |
| --- | --- | --- |
| 400 | the request itself is wrong, retrying it won't help | unknown type, over a cap, blank title, empty pick |
| 401 | no session | every `/api/**` endpoint without a login |
| 404 | the thing doesn't exist **for you** | someone else's habit or instance, an unknown id |
| 409 | the request is fine but clashes with the current state | duplicate title, tapping yesterday's or a `FAILED` instance |
| 200 vs 201 | 201 when something new was created, 200 for a repeat | a retried activity, a second tap |

Someone else's id is a 404, not a 403: a 403 would confirm that the id exists.

**A rejected request leaves no trace**

- `ResponseStatusException` is a `RuntimeException`, and `@Transactional` rolls back on runtime
  exceptions. So a 400 thrown after something was written undoes the write. Checked exceptions
  do **not** roll back by default (`rollbackFor` changes that), a classic interview question.
- **You can't catch a database error and carry on in the same transaction in Postgres.** After a
  failed statement, every next one fails with `current transaction is aborted`. In `create`, the
  `catch` throws a 409 at once, so that is fine; continuing after it (calling `generateFor`)
  would not be. That is why the generator uses `ON CONFLICT` instead of catching duplicates.

**Indexes: what the queries use**

- Covered by a unique key's index: the repeat check `(user_id, client_request_id)`, one instance
  per habit and day `(habit_id, period_start)`, the aura idempotency `(user_id, source,
  period_start)`.
- **Not covered:** today's list, the match, the daily close and the streak all filter
  `habit_instance` by `user_id` (and `period_start`); the day cap filters `activity` by
  `user_id, activity_type_code, created_at`. Postgres can use the `activity` unique key for the
  `user_id` part only, and nothing for `habit_instance.user_id`. With a few players it doesn't
  matter; for real data the answer is a migration with
  `CREATE INDEX ON habit_instance (user_id, period_start)` and
  `CREATE INDEX ON activity (user_id, activity_type_code, created_at)`. Knowing this, and
  checking it with `EXPLAIN`, is what an interviewer looks for.

## Still open

- **Step 10, the clock tests** (practice; the plan's step 10 section says what to build).
- **Streak milestones** need `habit_id` in the `xp_event` key first (section 13).
- The aura amounts (+10, −5, +3) are placeholders, and whether aura can go below zero is
  undecided.
- The day caps are below the per-activity caps for km, min and times, so only the reps
  per-activity cap can ever be hit. Harmless; worth one sentence if asked.
- No test checks the seeded starter habits against the day caps.
- The missing indexes (section 16).
- Two taps at the same moment are day 2's race: both pass the repeat check and the loser hits
  the `UNIQUE` key. Day 2's step 9 is still open.
- `HabitService` still imports `StarterHabitResponse` from the controller (the direction issue
  from section 7); moving it next to `TodayHabit` would finish that.

## Questions to be able to answer

1. Why copy the starter pack into each player's rows instead of sharing one catalogue?
2. Why one `habit_instance` row per day instead of a "done today" flag on `habit`?
3. Why does `habit_instance` have a `user_id` when `habit` already has one?
4. What makes the generator safe to run twice, or twice at the same moment? Why not check first
   in Java?
5. Why does `generateFor` take `today` as a parameter instead of reading the clock?
6. Why `xp_event.period_start` when there is already `created_at`?
7. Why is the unique index on `xp_event` partial?
8. In `addStarterHabits`, why is checking first fine, when it wasn't in the generator?
9. Why `orElseThrow()` without an argument for the user, but with a 404 for a habit id?
10. When may you edit a migration, and what happens to a database that already ran it?
11. Why doesn't the tap set `DONE` itself?
12. Why is the tap's `clientRequestId` derived from the instance id?
13. Why does `complete` read the status again after `log`, instead of returning the entity's?
14. What makes the daily reset safe to run every 15 minutes, or on two servers?
15. How does a `@Scheduled` method get called at all?
16. Why is `DailyResetJob` a separate bean instead of a method on `HabitService`?
17. Why so much plain SQL next to JPA?
18. Why is the day cap checked after the repeat check, and why lock the `app_user` row?
19. How do you turn a duplicate key into a 409, and why `saveAndFlush` there?
20. Explain the streak query. What does `day - ROW_NUMBER()` do?
21. Why weren't per-habit streak milestones built, and what is the `NULL` trap in the fix?
22. How does the match tell `log` which habits it completed?
23. Does a rejected activity leave anything in the database? What if the exception were checked?
24. Which of your queries would get slow first, and what would you do?

## Answers

Short enough to say out loud. Each one ends with what to point at in the code.

**1. Why copy the pack instead of sharing a catalogue?**
A player's habit is theirs to change: switch off, later edit. With a shared row, a change would
affect everyone, or need a per-player override table, which is a copy with extra steps. Copied,
a later migration that rebalances a pack only affects new players, and existing histories stay
consistent. The cost is a few duplicate rows per player, which is nothing.
*Point at:* `starter_habit` vs `habit` in V4, `addStarterHabits`.

**2. Why an instance per day?**
The instances are the history. A streak is consecutive days with a `DONE` row; a missed day is
a day whose rows stayed `OPEN`; the daily close judges one day's rows. A flag would be
overwritten every midnight and keep none of that. The unique key on `(habit_id, period_start)`
also gives the generator its idempotency for free.
*Point at:* `habit_instance` in V4, `generateFor`.

**3. Why the repeated `user_id`?**
Every query on instances filters by player and day: today's list, the daily close, the streak.
With the column on the instance, those are one-table queries with a simple index; without it,
each needs a join to `habit`. It's safe to denormalise because a habit never changes owner, so
the copy can't go stale.
*Point at:* `habit_instance.user_id`, the `WHERE user_id = :userId` in the queries.

**4. What makes the generator idempotent and concurrency-safe?**
The database: `UNIQUE (habit_id, period_start)` plus `ON CONFLICT DO NOTHING`, in one statement.
Postgres checks and inserts atomically per row, so a second run, or a parallel one, inserts
nothing. Checking first in Java is check-then-act: two callers can both see "missing" and both
insert, and the second throws. In Postgres that error also aborts the transaction. You could fix
the loop with a row lock or per-insert transactions, but that's more code and more queries for
the same result.
*Point at:* `generateFor`, `pickingTheSameHabitsAgainChangesNothing`.

**5. Why is `today` a parameter?**
"Today" is the player's local date, not the server's. At 23:00 UTC it is already tomorrow in
Tokyo. Only the caller knows which player and timezone it is working for. And a method that
reads no clock is deterministic: the test passes a date and checks the rows.
*Point at:* `generateFor(Long, LocalDate)`, the `clock.withZone(...)` in `addStarterHabits`.

**6. Why `period_start` next to `created_at`?**
`created_at` is when the row was written; `period_start` is the local day the event judges. The
close for Monday runs after Monday ends in the player's zone, which is Tuesday in UTC or later
after an outage. Deriving the day from `created_at` would need the timezone at that moment and
breaks on late runs. And the unique key for "one perfect day per day" needs the day as a column.
*Point at:* `xp_event.period_start`, `xp_event_period_uq` in V4.

**7. Why a partial unique index?**
Activity events have no `period_start`; they're limited by `UNIQUE (activity_id, stat)` already.
A plain unique index on `(user_id, source, period_start)` would treat all their `NULL`s as
distinct anyway, but the `WHERE period_start IS NOT NULL` says the intent and keeps the index to
the rows it is for.
*Point at:* `xp_event_period_uq`.

**8. Why is check-then-insert fine in `addStarterHabits`?**
The check reads `starter_habit`, which is seed data: no request can add or remove a starter
habit between the check and the insert, so there's no race to lose. The race-prone part, a
duplicate habit, is handled by the unique key and `ON CONFLICT`, not by the check. The check has
to come first, because after the insert a smaller count could also mean "already had it".
*Point at:* `checkTitlesInPack`, `aTitleOutsideThePlayersPackIsABadRequestAndAddsNothing`.

**9. Why two kinds of `orElseThrow`?**
It depends on whose fault an empty result is. The user behind a session always exists; if it
doesn't, that's a bug, and the default `NoSuchElementException` becomes a 500, which is honest. A
habit id comes from the URL; a wrong one is the client's mistake, so it's a 404 with a message.
*Point at:* `addStarterHabits`, later `setActive`.

**10. When may you edit a migration?**
Until it's merged to `main`. Flyway stores a checksum per applied migration; if the file
changes afterwards, every database that ran it refuses to start (checksum mismatch). On a
feature branch only CI (fresh database each run) and your own local database have run it, so a
local reset is enough. After the merge, other environments have it, and a fix is a new
migration (`V1.1` corrected `V1` that way).
*Point at:* CLAUDE.md, `V1.1__units_activity_types.sql`.

**11. Why doesn't the tap set `DONE`?**
So there is one way to complete a habit: an activity that matches it. The tap logs an activity
with the habit's type and threshold, and the match in `log` completes it. A manual activity
completes the habit the same way, no endpoint can set a status or grant XP directly, and there
is one code path to test.
*Point at:* `completeMatchingHabits`, `aMatchingActivityLoggedByHandCompletesTheHabitToo`.

**12. Why a derived `clientRequestId`?**
It makes the tap idempotent with day 2's machinery. The same instance always gives the same
UUID, so a second tap is a repeat: `log` finds the existing activity and returns early, with no
second activity and no second XP. A UUID from the client would trust the client to reuse it.
*Point at:* `UUID.nameUUIDFromBytes` in `complete`, `aSecondTapChangesNothing`.

**13. Why re-read the status?**
The instance was loaded by JPA before `log` ran, and the match changed the row with plain SQL.
Hibernate doesn't know, so the entity in the persistence context still says `OPEN`. Re-reading
with `JdbcClient` (or `entityManager.refresh`) returns the database's truth.
*Point at:* `view(...)` in `HabitService`, `aTapCompletesTheHabitAndPaysItsXp`.

**14. What makes the daily reset safe to repeat?**
Every statement is idempotent: failing `OPEN` rows of past days does nothing the second time, the
aura insert hits the partial unique index and `ON CONFLICT DO NOTHING` skips it, and the
generator skips existing instances. So a second run, a run every 15 minutes, or two servers
running it at once, all end in the same rows. The guarantee is in the database, not in "the job
runs once".
*Point at:* `rollOver`, `xp_event_period_uq`, the step 10 test that runs the job twice.

**15. How does a `@Scheduled` method get called?**
`@Component` puts the job into the application context. `@EnableScheduling` registers a bean
post-processor that finds `@Scheduled` methods on every bean and hands them to a
`TaskScheduler`, which fires them by the cron expression. Without `@EnableScheduling` the
annotation does nothing, silently; the property switch on `SchedulingConfig` uses that to turn
the job off in tests.
*Point at:* `SchedulingConfig`, `DailyResetJob`.

**16. Why a separate bean for the job?**
`@Transactional` works through a proxy, and only calls from outside the bean go through it.
From the job, each `rollOver` call is an outside call, so each user gets their own transaction:
one failing user rolls back alone and the loop carries on. As a method on `HabitService`, the
calls would be on `this`, skip the proxy, and run without a transaction per user.
*Point at:* `DailyResetJob.resetUsers`, the `try`/`catch` per user.

**17. Why plain SQL next to JPA?**
Each where it fits. JPA for loading and saving one entity; `JdbcClient` for set-based statements
JPA can't express or would do row by row: `INSERT ... SELECT ... ON CONFLICT`, a conditional
bulk `UPDATE`, `COUNT(*) FILTER`. One statement is also atomic, which is what makes the
generator, the match and the reset race-free. The SQL could move into a repository class to
keep services to the rules.
*Point at:* `generateFor`, `completeMatchingHabits`, `rollOver`.

**18. The day cap's order and the lock?**
The repeat check first, because a retry of an accepted activity must return the original even if
the day is full by now; otherwise a client retrying after a timeout would get a 400 for something
that was saved. The lock: two parallel requests can read the same sum and both pass.
`SELECT ... FROM app_user ... FOR UPDATE` makes the second wait until the first commits. The
player's row, because it always exists, one per player; locking today's activities wouldn't stop
new inserts, and the first activity of the day has none to lock.
*Point at:* `checkDayCap`, `aRetryOnAFullDayStillReturnsTheOriginal`.

**19. Duplicate key to 409?**
The unique key `(user_id, title)` decides, not a check first (which would race). Spring
translates the Postgres error into `DataIntegrityViolationException`; catch it and throw a 409.
`saveAndFlush`, because a plain `save` may hold the insert until commit, outside the `try`.
*Point at:* `HabitService.create`, `aDuplicateTitleIsAConflict`.

**20. The streak query?**
Number each habit's done days in order (`ROW_NUMBER() OVER (PARTITION BY habit_id ORDER BY day)`)
and subtract the number from the date. In a run of consecutive days both go up by one, so the
result stays the same; a gap makes it jump. Group by it and each group is one run; `HAVING
MAX(day) >= yesterday` keeps the one still alive. One query for all habits, no loop in Java.
*Point at:* `HabitService.STREAKS`, `aGapStartsTheStreakAgain`.

**21. Why no milestones?**
The idempotency key `(user_id, source, period_start)` allows one `STREAK` event per player per
day, so a second habit's milestone would be skipped by `ON CONFLICT` without an error. The fix
puts `habit_id` in the key, but `NULL`s are distinct in a unique index, so every perfect-day row
(no habit) would stop conflicting and the close would pay twice. `NULLS NOT DISTINCT` (Postgres
15+) fixes that.
*Point at:* `xp_event_period_uq` in V4, step 12 in `day-3.md`.

**22. How does `log` know what was completed?**
`UPDATE ... RETURNING h.threshold` returns a row for each instance the statement actually changed,
so `log` gets exactly the completed habits, atomically. A second `SELECT` afterwards could not
tell "completed now" from "completed earlier today", and would be another query.
*Point at:* `completeMatchingHabits`, `aHabitAlreadyDoneTodayCannotBeOverkilledLater`.

**23. Does a rejected activity leave anything?**
No: the 400 is a `ResponseStatusException`, a runtime exception, so the `@Transactional` method
rolls back everything it wrote. A checked exception would commit by default, unless
`rollbackFor` says otherwise. The tests check the database, not just the status code.
*Point at:* `amountOverTheCapIsRejectedAndLeavesNoTrace`, `theDayCapCountsEverythingLoggedToday`.

**24. What gets slow first?**
The queries on `habit_instance` by `user_id`: today's list on every app open, and the streak,
which reads every done day of the player. No index starts with `user_id` there. Check with
`EXPLAIN ANALYZE`, then add `(user_id, period_start)` in a new migration. The day cap's sum on
`activity` would want `(user_id, activity_type_code, created_at)`.
*Point at:* section 16.
