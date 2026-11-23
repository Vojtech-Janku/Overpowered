# Day 2 walkthrough -> classes, activities, the XP ledger and levels

Read this with the code open. Every "why" here is a question an interviewer could ask.

## 1. V2 migration: `V2__classes_aura.sql`

- **`player_class` is a lookup table with a `code` primary key** (`FIGHTER`, `SORCERER`, `BARD`).
  Fixed lists that are seeded in a migration get a readable natural key; rows created at runtime
  (users, activities) get a generated `id`. The code reads well in the API and in queries, and
  it never changes.
- **A user has one class, so it is a foreign key column** (`app_user.class_code`), not a join
  table. A join table is for many-to-many, or for a link that carries its own data.
- `ADD COLUMN ... NOT NULL` with no default works only because `app_user` is empty when V2 runs.
  On a live table, it would need a default, or three steps: add it as nullable, fill it, then
  add `NOT NULL`.
- **Why a table and not a Java enum:** the database can enforce the foreign key, the frontend can
  list the classes from `GET /api/classes`, and on day 3 each class gets its starter habits
  (`class_starter_habit`), which need a row to point at.
- `AURA` is just another stat row. Nothing writes aura XP yet; day 3 does.

## 2. Picking a class at registration: `user/`

- `RegistrationRequest.classCode` is `@NotBlank`. `RegistrationService.checkClassExists` turns an
  unknown code into a 400 with `"Unknown class '...'"`. Checking first is safe here, unlike the
  username: classes are fixed data, so nothing can create or delete one between the check and
  the insert. The foreign key is the safety net anyway.
- `PlayerClassController` serves `GET /api/classes`. It is public in `SecurityConfig`, because
  the register page needs it before anyone is logged in.
- The controller returns `PlayerClassResponse` records, not the `PlayerClass` entity (see
  question 1).

## 3. V3 migration: `V3__activities_xp_events.sql`

Two tables, with two different jobs:

| | `activity` | `xp_event` |
| --- | --- | --- |
| What it records | what the player did, in real units (12 km) | what they earned, per stat (120 CON) |
| Who writes it | the player, through the API | only the server |
| Rows per action | one | one per stat the activity trains, or zero |

- `amount numeric` with `CHECK (amount > 0)`: exact decimals, so 5.35 km is stored as 5.35.
- **`client_request_id uuid NOT NULL` with `UNIQUE (user_id, client_request_id)`** is story 1,
  idempotent submission. The client makes a UUID when the player taps "log", and sends the same
  one on every retry. The `NOT NULL` matters: Postgres treats two `NULL`s as different, so a
  nullable column would let every request without an id through the `UNIQUE` check.
- `xp_event.source` is a `NOT NULL` code with a `CHECK` list (`ACTIVITY`, `HABIT`,
  `PERFECT_DAY`). It is machine-readable, not a description: day 3's unique keys use it to make
  sure a habit or a perfect day pays out once.
- `UNIQUE (activity_id, stat)`: one activity can't pay the same stat twice.
- `CHECK (amount > 0 OR stat = 'AURA')`: XP only goes up, except aura, which can be lost.
- **XP is an append-only ledger.** No row is updated; totals and levels are derived from it
  (sections 5 and 6).

## 4. Logging an activity: `activity/`

Layers, each with one job:

- **`ActivityController`** is HTTP only. `@Valid @RequestBody ActivityRequest` rejects a bad body
  with a 400 before any code runs (`@NotBlank`, `@NotNull @Positive`). `@AuthenticationPrincipal`
  gives the user's id; the client never sends it. The response is 201 for a new activity and 200
  for a repeat.
- **`ActivityService.log`** holds the logic, in one `@Transactional` method:
  1. **Repeat?** `findByUserIdAndClientRequestId` (Spring Data writes the query from the method
     name). If one exists, return it with `created = false`: no new XP.
  2. **Type and mapping**: one `JdbcClient` query joins `activity_type` and
     `activity_type_stat`. No rows means an unknown type: 400. It's SQL, not JPA, because the
     mapping table has a two-column key, and an `@EmbeddedId` class is a lot of boilerplate for a
     read-only lookup.
  3. **Cap**: 500 km, 600 min or 1000 reps per activity, or a 400.
  4. **`saveAndFlush`**: the insert runs now, so the generated id is known for the XP rows.
  5. **XP**: `amount × xp_per_unit`, rounded down with `RoundingMode.FLOOR`. A result of 0 is
     skipped (0.05 km earns nothing, and the table forbids 0 XP rows).
- **`@Transactional`** makes it all or nothing: if an XP insert fails, the activity is rolled
  back too, so there is never an activity without its XP. It is Spring's annotation
  (`org.springframework.transaction.annotation`), not `jakarta.transaction`.
- **Time** comes from the injected `Clock`, as everywhere.
- **Entities**: camelCase fields mapped to snake_case columns automatically; `BigDecimal` for
  `numeric`, `UUID` for `uuid`, `Instant` for `timestamptz`. `userId` is a plain `Long`, not a
  `@ManyToOne AppUser`, because nothing here needs the whole user.

## 5. Levels: `progression/LevelCurve.java`

- Level `n` needs `round(60 · n^1.5)` total XP: 60, 170, 312, 480, 671, ... The first level comes
  with one run, and each level after that costs a little more than the one before.
- **A pure function, no Spring, no database**, so it gets fast plain unit tests.
- **Levels are derived, never stored.** Tuning the curve changes every player's level at once,
  and the stored data stays the same. With a stored level, every player would need a data
  migration.
- The `double` from `Math.pow` is used only for the threshold, and rounded at once. Finding the
  level is an integer loop that counts thresholds, so there's no floating-point edge case at
  exactly 170 XP.
- Negative totals (aura, later) count as 0.

## 6. Status: `GET /api/me/status`

- `StatusService` runs one aggregate query:
  ```sql
  SELECT s.code, COALESCE(SUM(e.amount), 0) AS total_xp
  FROM stat s
  LEFT JOIN xp_event e ON e.stat = s.code AND e.user_id = :userId
  GROUP BY s.code ORDER BY s.code
  ```
  - The **`LEFT JOIN` from `stat`** returns every stat, including the ones with no XP yet.
  - **`COALESCE`** turns their `NULL` sum into 0.
  - The `user_id` condition is **in the `ON`, not the `WHERE`**. In the `WHERE`, it would drop
    the stats with no XP rows and turn the query back into an inner join.
- Each total goes through `LevelCurve.of`. The class comes from the user row.
- Later (the plan's `EXPLAIN ANALYZE` story), this query gets an index on
  `xp_event (user_id, stat)` and a measured before and after.

## 7. Tests

- **`LevelCurveTest`** (unit, 12 tests): it checks the curve's rules, not its numbers. A
  threshold minus one is still the previous level, every level costs more than the last, and
  level 1 is within reach of one activity. It uses `totalXpFor`, so the tests survive retuning.
- **`ActivityFlowIntegrationTest`** (Testcontainers, 12 tests): from the HTTP request to the
  status:
  - a repeat gives a 200 with the same id and XP once
  - 5.35 km gives 53 XP
  - 501 km is a 400 that stores nothing
  - a player sees only their own activities, and everything needs a login
- Every test registers its own player with a random username, because all test classes share
  one database.
- **A test should be able to fail.** Changing `FLOOR` to `CEILING` made two tests fail, so the
  rounding is really checked.

## Still open

**The race (step 9).** Two identical requests at the same moment can both pass the repeat check
and both insert. The `UNIQUE` constraint lets one win, and the other gets a
`DataIntegrityViolationException`, which is a 500 right now. The fix:

- Catch it **outside** the `@Transactional` method: Postgres refuses any further query in a
  transaction after an error.
- Look up the winner's activity in a new transaction, and return it.
- Add a test that sends the same request from several threads at once.

## Questions to be able to answer

1. Why return `PlayerClassResponse` instead of the `PlayerClass` entity (and `MeResponse`
   instead of `AppUser`)?
2. How is `xp_event` different from `activity`? When would you not need it?
3. How does a repeated request avoid paying XP twice? What still goes wrong under concurrency,
   and how do you fix it?
4. Why `BigDecimal` and not `double` for the amount? Why round down?
5. Why are levels derived and not stored? What does that cost?
6. Why is the class a table and not a Java enum? Why not a `user_class` join table?
7. What does `@Transactional` guarantee in `ActivityService.log`? What would break without it?
8. In the status query, why `LEFT JOIN`, why `COALESCE`, and why is `user_id` in the `ON`?
9. Why does `client_request_id` have to be `NOT NULL` when it already has a `UNIQUE` key?

## Answers

Short enough to say out loud. Each one ends with what to point at in the code.

**1. Why return `PlayerClassResponse` instead of the `PlayerClass` entity?**
The entity is the database's shape; the response is the API's contract. If they're the same
object, renaming a column changes the JSON and breaks clients. Adding a field to the entity,
like the password hash on `AppUser`, puts it in the JSON too, unless someone remembers to hide
it. A record lists exactly the fields the client gets. Jackson serializing an entity can also
trigger lazy loading, or loop forever on two-way relationships. And the response can differ from
the table: `ActivityResponse` leaves out `clientRequestId` and `userId`.
*Point at:* `PlayerClassResponse.of`, `MeController.MeResponse`, `ActivityResponse.of`.

**2. How is `xp_event` different from `activity`? When would you not need it?**
An activity is a fact about the real world, in its own unit (12 km), sent by the player. An XP
event is the game's reward, per stat, decided by the server, and it records why it was given
(`source`). One activity can pay several stats, or none. Some XP has no activity at all: habits,
perfect days and aura on day 3. Status is one `SUM` over one table, whatever the source. You
could drop it if XP only ever came from activities, through one fixed formula. Then XP could be
computed from `activity` on the fly. But changing a rate would rewrite everyone's history, and
every new source of XP would need its own table in that query.
*Point at:* V3, `StatusService`.

**3. How does a repeated request avoid paying XP twice?**
The client sends a UUID it made once per action. It sends the same one on every retry, whether
after a timeout, a lost response or a double tap. The service looks it up first, and if it exists, it returns
the stored activity with a 200 and writes no XP. Under concurrency, two requests can both miss
the lookup. Then the `UNIQUE (user_id, client_request_id)` constraint lets exactly one insert
win, so the data is right. But the loser currently gets a 500. The fix is to catch
`DataIntegrityViolationException` outside the transaction (Postgres aborts the transaction on an
error), look up the winner in a fresh transaction, and return it as a 200.
*Point at:* `ActivityService.log` step 1, V3's `UNIQUE`, `repeatedRequestReturnsTheOriginalAndGivesXpOnce`.

**4. Why `BigDecimal` and not `double`? Why round down?**
A `double` is binary, so 5.35 is stored as 5.3499999... In this case, 5.35 × 10 floored gives 53
anyway, but similar edge cases can give one XP less than they should, and the stored amount
would not be what the player typed. `BigDecimal` matches Postgres `numeric` exactly. Rounding
down means the server never gives more than was earned, and it's predictable. Logging 0.5 km
twenty times gives the same XP as 10 km once, minus at most the fractions, so splitting an
activity never pays more.
*Point at:* `Activity.amount`, `RoundingMode.FLOOR`, `fractionalXpIsRoundedDown`.

**5. Why are levels derived and not stored?**
The ledger is the single source of truth. A stored level is a second copy that can drift out of
sync with it, and retuning the curve would mean a data migration for every player. Derived, a
curve change is one line of code. The cost is a `SUM` over the player's XP rows on each status
read. That's cheap with an index on `(user_id, stat)`. If it ever got slow, the next step would
be a cached total that's updated in the same transaction. That's a cache, not the truth.
*Point at:* `LevelCurve`, `StatusService`.

**6. Why is the class a table, not an enum? Why not a join table?**
In a table, the database enforces that `class_code` is valid, the frontend can list the classes
through the API, and other tables can point at a class (starter habits on day 3). Adding one
is a migration, not a redeploy with a changed enum that must match the data. It's a foreign key
column and not a join table because a player has exactly one class. A join table is for
many-to-many. It would let a player have two classes or none, unless you add more constraints.
*Point at:* V2, `app_user.class_code`.

**7. What does `@Transactional` guarantee in `log`?**
The activity and its XP events are saved together or not at all. Without it, each `save` would
commit on its own. A failure after the activity insert, like a constraint or a crash, would
leave an activity that paid nothing, and a retry with the same request id would then be treated
as a repeat and never pay. It only works when the method is called from another bean (here, the
controller): Spring adds the transaction through a proxy around the bean, so a call from inside
the same class skips the proxy and gets no transaction.
*Point at:* `ActivityService.log`.

**8. Why `LEFT JOIN`, `COALESCE`, and `user_id` in the `ON`?**
The status should show every stat, including those at 0. A `LEFT JOIN` from `stat` keeps a row
for each stat even with no matching XP. Those rows have a `NULL` sum, and `COALESCE` makes it 0.
If `e.user_id = :userId` were in the `WHERE`, it would run after the join and drop exactly
those rows (their `e.user_id` is `NULL`), which turns the query back into an inner join.
*Point at:* `StatusService.status`, `newPlayerHasEveryStatAtZero`.

**9. Why `NOT NULL` on `client_request_id` when it has a `UNIQUE` key?**
In Postgres, `NULL` means "unknown", and two unknowns are never equal. So a `UNIQUE` key lets any
number of rows with `NULL` through. A client that forgot the id would get no protection against
duplicates at all. `NOT NULL` in the table and `@NotNull` on the request make the id required, so
the guarantee holds for every activity.
*Point at:* V3, `invalidBodyIsABadRequest`.
