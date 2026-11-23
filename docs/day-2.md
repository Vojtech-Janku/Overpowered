# Day 2 -> classes, activities, XP ledger, levels

Goal: log an activity, the server derives the XP, and `GET /api/me/status` shows your levels.
You write it; Claude reviews and explains. The overall plan is in [PLAN.md](PLAN.md).

## Decide first

- [x] Classes: Fighter, Sorcerer, Bard (names only; taglines and starter habits come on day 3)
- [x] XP curve: how much total XP each level costs. Chosen: level `n` needs `round(60 · n^1.5)`
  in total (60, 170, 312, 480, ...)
- [x] Caps on manual input: the largest `amount` one activity may log, per unit, e.g. 500 km,
  600 min, 1000 reps

## Steps

1. [x] Branch off `main` (`day2_classes_xp`)
2. [x] **V2 migration:** `AURA` stat, `player_class` with its rows, `app_user.class_code NOT NULL`
3. [x] **Class pick at registration:** `classCode` in `RegistrationRequest` and `AppUser`, a 400 for an
   unknown class, public `GET /api/classes`, the dropdown on the register page, tests
4. [x] **V3 migration:**
   - `activity` (what you did, in real-world units): id, user_id, activity_type_code, amount
     (in the type's unit: km, min or reps), client_request_id (uuid), created_at;
     `UNIQUE (user_id, client_request_id)`, `CHECK (amount > 0)`. The unique key is story 1
     (idempotent submission); see PLAN.md
   - `xp_event` (what you earned, in XP, per stat): id, user_id, stat, amount, reason,
     activity_id (null for XP that no activity caused, like aura), created_at;
     `UNIQUE (activity_id, stat)`; `CHECK (amount > 0 OR stat = 'AURA')`
5. [x] **Activities:** an `Activity` entity, `POST /api/activities` and `GET /api/activities`. The
   service validates against the caps, saves the activity and writes one `xp_event` per row of
   `activity_type_stat`, all in one `@Transactional` method. A repeated `clientRequestId` returns the
   activity already stored, with no new XP
6. [x] **Level maths:** a pure function from total XP to level and XP to next level. No Spring, no
   database, so it gets plain unit tests
7. [x] **`GET /api/me/status`:** class, level per stat, XP to next level. One `SUM ... GROUP BY stat`
   query through `JdbcClient` (the aggregate the `EXPLAIN ANALYZE` story is built on later):
   ```sql
   SELECT s.code, COALESCE(SUM(e.amount), 0) AS total_xp
   FROM stat s
   LEFT JOIN xp_event e ON e.stat = s.code AND e.user_id = :userId
   GROUP BY s.code;
   ```
8. [x] **Tests:** unit tests on XP and level maths; one integration test that posts an activity and
   reads it back from the status endpoint; one for a rejected over-cap activity; one that posts the same
   request twice and asserts XP once
9. [ ] **The race (story 1's interview point):** two identical requests at the same moment both
   pass the repeat check; the loser hits the `UNIQUE` constraint and gets a 500. Catch the
   `DataIntegrityViolationException` outside the `@Transactional` method and return the stored
   activity (see "The race" below), then add a test that fires the same request from several
   threads at once and asserts one activity and XP once

## Done when

- unit tests on XP and level maths pass
- the integration test from activity to status passes
- CI is green, the branch is merged to `main`

## Not today

Habits, aura events and streaks (day 3). Aura exists only as a stat row; nothing
writes it yet. There is no endpoint that grants XP directly, and there never will be.

## Rules worth remembering

- A migration is editable until it is merged to `main`; after that, changes go in a new one.
  After editing a migration you already ran locally: `docker compose down -v`.
- Fixed lists you seed in migrations get a `code` primary key; things created at runtime get a
  generated `id`.
- One-to-many (a user has one class) is a foreign key column; a join table is for many-to-many or
  a link that carries its own data (like `xp_event`).

## Step 5 in detail

### Files

Put them in a new package, `io.github.vojtechjanku.overpowered.activity` (package by feature: an
activity is not a user thing).

| File | Job |
| --- | --- |
| `Activity.java`, `XpEvent.java` | entities for the two V3 tables |
| `ActivityRepository.java`, `XpEventRepository.java` | `JpaRepository` interfaces |
| `ActivityRequest.java` | record: the POST body, with validation |
| `ActivityResponse.java` | record: what the API returns |
| `ActivityService.java` | the logic, in one `@Transactional` method |
| `ActivityController.java` | HTTP only: read the request, call the service, shape the response |

### Entities

- `@Table(name = "activity")` and `@Table(name = "xp_event")`.
- camelCase fields (`userId`, `activityTypeCode`, `clientRequestId`, `createdAt`). Spring maps them
  to the snake_case columns by itself, as it does for `AppUser.classCode`.
- Java types must match the SQL types:

  | SQL | Java |
  | --- | --- |
  | `bigint` | `Long` |
  | `numeric` | `BigDecimal` (not `float`: 5.3 cannot be stored exactly in a float) |
  | `integer` | `int` (or `Integer`) |
  | `uuid` | `java.util.UUID` |
  | `timestamptz` | `Instant` |
  | `varchar` | `String` |

- A `protected` no-arg constructor for Hibernate, a public constructor with every field except
  `id`, getters, no setters. The same shape as `AppUser`.
- `userId` and `activityId` stay plain `Long`s, not `@ManyToOne` objects: nothing here needs the
  whole user, and the logged-in principal already gives the id.

### Request

```java
public record ActivityRequest(
        @NotBlank String activityTypeCode,
        @NotNull @Positive BigDecimal amount,
        @NotNull UUID clientRequestId) { }
```

Jackson turns the UUID string in the JSON into a `UUID` by itself.

### Service: `ActivityService.log(long userId, ActivityRequest request)`

1. **Repeat?** `activities.findByUserIdAndClientRequestId(userId, request.clientRequestId())`. If
   it finds one, return it and stop: no new XP. Spring Data writes the query from the method name.
2. **Look up the type.** One SQL query through `JdbcClient` gives the unit and the stat mapping:
   ```sql
   SELECT t.unit, s.stat_code, s.xp_per_unit
   FROM activity_type t
   JOIN activity_type_stat s ON s.activity_type_code = t.code
   WHERE t.code = :code
   ```
   No rows means an unknown type: 400. Why SQL and not entities here: `activity_type_stat` has a
   two-column primary key, which in JPA needs an extra `@EmbeddedId` class. That is a lot of
   boilerplate for a read-only lookup.
3. **Cap.** If `amount` is above the cap for the unit, 400. The caps can be a constant
   `Map<String, BigDecimal>` (`"km"` -> 100, `"min"` -> 600, `"reps"` -> 1000).
4. **Save the activity** with `saveAndFlush`, so the insert runs now and the id is known.
5. **Write the XP.** For each mapping row: `amount * xp_per_unit`, rounded down
   (`.setScale(0, RoundingMode.FLOOR).intValueExact()`). Skip a result of 0: 0.05 km earns
   nothing, and the table's `CHECK` forbids a 0 XP row. Save an `XpEvent` with source `ACTIVITY`.
6. **Time** comes from the injected `Clock`, as in `RegistrationService`.

The method is `@Transactional`: if an XP insert fails, the activity is rolled back too, so there
is never an activity without its XP.

### The race (story 1's interview point; add it with its test in step 8)

Two identical requests at the same moment can both pass step 1 and both insert. The `UNIQUE`
constraint lets one win; the other gets a `DataIntegrityViolationException`. The right answer is
to return the winner's activity, not an error. The catch: after an error, Postgres aborts the
transaction and refuses any further query in it. So catch the exception **outside** the
`@Transactional` method (for example in the controller), and look the activity up again there,
in a new transaction.

### Controller

- `POST /api/activities`: `@Valid @RequestBody ActivityRequest request` and
  `@AuthenticationPrincipal AppUserPrincipal me`, then `service.log(me.id(), request)`. Return a
  `ResponseEntity`: 201 for a new activity, 200 for a repeat. The service can return a small
  record with the activity and a `boolean created`.
- `GET /api/activities`: the player's activities, newest first,
  `activities.findByUserIdOrderByCreatedAtDesc(me.id())`, mapped to `ActivityResponse`. No
  `@RequestParam`: a required parameter the caller doesn't send makes every request a 400.
- `ActivityResponse`: `id`, `activityTypeCode`, `amount`, `createdAt`. The XP shows up in the
  status endpoint (step 7).

POSTs need the CSRF token, so the easiest way to try the endpoint is the step-8 integration
test (`.with(csrf())`), not curl.
