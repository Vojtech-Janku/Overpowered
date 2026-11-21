# Day 2 -> classes, activities, XP ledger, levels

Goal: log an activity, the server derives the XP, and `GET /api/me/status` shows your levels.
You write it; Claude reviews and explains. The overall plan is in [PLAN.md](PLAN.md).

## Decide first

- [x] Classes: Fighter, Sorcerer, Bard (names only; taglines and starter quests come on day 3)
- [ ] XP curve: how much total XP each level costs. Placeholder idea: level `n` needs `100 * n²`
- [ ] Caps on manual input: the largest `amount` one activity may log, per unit, e.g. 100 km,
  600 min, 1000 reps

## Steps

1. [x] Branch off `main` (`day2_classes_xp`)
2. [x] **V2 migration:** `AURA` stat, `player_class` with its rows, `app_user.class_code NOT NULL`
3. [x] **Class pick at registration:** `classCode` in `RegistrationRequest` and `AppUser`, a 400 for an
   unknown class, public `GET /api/classes`, the dropdown on the register page, tests
4. [ ] **V3 migration:**
   - `activity` (what you did, in real-world units): id, user_id, activity_type_code, amount
     (in the type's unit: km, min or reps), client_request_id (uuid), created_at;
     `UNIQUE (user_id, client_request_id)`, `CHECK (amount > 0)`. The unique key is story 1
     (idempotent submission); see PLAN.md
   - `xp_event` (what you earned, in XP, per stat): id, user_id, stat, amount, reason,
     activity_id (null for XP that no activity caused, like aura), created_at;
     `UNIQUE (activity_id, stat)`; `CHECK (amount > 0 OR stat = 'AURA')`
5. [ ] **Activities:** an `Activity` entity, `POST /api/activities` and `GET /api/activities`. The
   service validates against the caps, saves the activity and writes one `xp_event` per row of
   `activity_type_stat`, all in one `@Transactional` method. A repeated `clientRequestId` returns the
   activity already stored, with no new XP
6. [ ] **Level maths:** a pure function from total XP to level and XP to next level. No Spring, no
   database, so it gets plain unit tests
7. [ ] **`GET /api/me/status`:** class, level per stat, XP to next level. One `SUM ... GROUP BY stat`
   query through `JdbcClient` (the aggregate the `EXPLAIN ANALYZE` story is built on later):
   ```sql
   SELECT s.code, COALESCE(SUM(e.amount), 0) AS total_xp
   FROM stat s
   LEFT JOIN xp_event e ON e.stat = s.code AND e.user_id = :userId
   GROUP BY s.code;
   ```
8. [ ] **Tests:** unit tests on XP and level maths; one integration test that posts an activity and
   reads it back from the status endpoint; one for a rejected over-cap activity; one that posts the same
   request twice and asserts XP once

## Done when

- unit tests on XP and level maths pass
- the integration test from activity to status passes
- CI is green, the branch is merged to `main`

## Not today

Quests, aura events and streaks (day 3). Aura exists only as a stat row; nothing
writes it yet. There is no endpoint that grants XP directly, and there never will be.

## Rules worth remembering

- A migration is editable until it is merged to `main`; after that, changes go in a new one.
  After editing a migration you already ran locally: `docker compose down -v`.
- Fixed lists you seed in migrations get a `code` primary key; things created at runtime get a
  generated `id`.
- One-to-many (a user has one class) is a foreign key column; a join table is for many-to-many or
  a link that carries its own data (like `xp_event`).
