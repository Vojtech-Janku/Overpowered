# Day 3 walkthrough -> habits (steps 2 to 5)

Read this with the code open. Every "why" here is a question an interviewer could ask. This
covers the schema, the entities, the generator and the starter-habit pick; later steps get
added as they are done.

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
  1. `checkTitlesInPack`: count the picked titles that exist in the player's pack; fewer than the
     distinct titles sent (`new HashSet<>(titles).size()`, so a repeated title isn't miscounted)
     → 400;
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

## 7. Tests: `HabitFlowIntegrationTest` (7 tests)

- The pack of the player's class, and only the picked titles are copied.
- A pick gives active habits and `OPEN` instances for today.
- **Picking again changes nothing** (the unique key plus `ON CONFLICT`).
- A title from another class's pack, or an invented one, is a 400 that saves nothing.
- An empty list is a 400 (`@NotEmpty`), and both endpoints need a login.
- **The tests count rows in the database, not just the response.** The JSON says what the API
  claims; the counts say what was saved. That matters most for "changes nothing" and "saves
  nothing".
- `GET /api/me` doesn't return the id, so the test stores the username in the test session and
  looks the id up with `JdbcClient`. Only the test reads that attribute.

**Debugging lesson:** when 21 of 33 tests fail at once, it is one startup error, not 21 bugs.
The Gradle console hides the cause; the reports have it:

```bash
grep -rhE "Caused by:|ERROR:" build/test-results/test/*.xml | sort | uniq -c | sort -rn | head
```

## Still open

- `HabitController`: `setActive` and `tap` take unannotated parameters (need `@PathVariable` and
  a body record), `tap` has no `me`, the services don't check ownership yet (steps 7 and 11).
- `HabitService.create` ignores `request.threshold()` and doesn't validate the activity type.
- `HabitResponse(Long Id, ...)` gives the JSON field `"Id"`; rename it to `id`.
- Day 2's race (step 9) is still open.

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
