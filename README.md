# Overpowered

[![CI](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml/badge.svg)](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml)

A real-life RPG habit tracker you can start using in under a minute. Register with a username
and a password, pick a class, press **Start**, and today's habits are already waiting, with no
habit to define and no note to write. Real activities (runs, practice, study) earn XP in stats,
stats level up, style earns **Aura**, and a guild of friends fights a weekly raid boss together.

Built with **Java 25, Spring Boot 4, PostgreSQL 18, Flyway, Docker and Testcontainers**, with a
plain-JavaScript installable web app as the frontend.

**Status:** the MVP is playable end to end, and CI is green. Still to come: a seeded demo user,
screenshots, an architecture diagram and a query-performance write-up (see [Roadmap](#roadmap)).

## What you can do

- **Zero setup.** Register by typing only a username and a password (the timezone comes from
  the browser, the display name defaults to the username), pick a class, and keep its
  pre-ticked starter habits. An end-to-end test asserts that this path ends in a checked-off
  habit in under 60 seconds.
- **One-tap habits.** Today's habits are on the status window; one tap checks a habit off and
  pays its XP. Habits can be switched off and on, and players can add their own.
- **Log anything else.** A free activity (a 5 km run, 30 minutes of study) pays XP, completes a
  matching habit, and hits the guild's boss.
- **Levels and Aura.** Each stat levels up on a growing curve. Aura can't be logged: it is earned
  by style (a perfect day, doing twice a habit's amount, the raid's killing blow) and lost by
  missing a day.
- **Streaks.** Each habit counts its own run of consecutive days.
- **Guilds and raids.** Create a guild, invite friends with a code, and fight a weekly boss whose
  HP scales with the guild. Every activity deals damage; exactly one hit lands the killing blow.
  A leaderboard ranks the guild by Aura.
- **Installable.** A web app manifest and a service worker make it installable on a phone or
  desktop.

## Run it

Needs Docker only.

```bash
cp .env.example .env
docker compose up --build
```

Open <http://localhost:8080> and register.

## Develop

Needs JDK 25 and Docker (Testcontainers starts Postgres for the tests).

```bash
./gradlew bootRun   # starts Postgres from compose.yaml by itself, then the app on :8080
./gradlew build     # compiles and runs every test, end-to-end tests included
```

The first build downloads the Chromium that the end-to-end tests drive (`playwrightInstall`).

## The engineering stories

The domain is small on purpose, so the interesting part is how the backend stays correct under
retries, concurrency and time zones. Each story has, or will have, a test that proves it.

### 1. Idempotent submission

A phone on a bad connection retries, and a player double-taps. Every activity carries a
`clientRequestId`, a UUID the client makes once per submission and reuses on a retry.
`UNIQUE (user_id, client_request_id)` on activities and a unique key on XP events make a repeat
a no-op: the server answers `200` with the original activity instead of `201`, and XP is paid
once. It's the same idea as the `Idempotency-Key` header in payment APIs.

- Code: `activity/ActivityService.java`; the client half is the "Log activity" form in
  `static/index.html`, which keeps the id until the server confirms it.
- Tests: `ActivityFlowIntegrationTest.repeatedRequestReturnsTheOriginalAndGivesXpOnce`,
  `RaidHitIntegrationTest.aRetriedActivityDoesNotHitTwice`.
- In progress: a test of two identical requests racing in parallel.

### 2. Atomic raid damage

Many guild members hit the same boss at once. Read-modify-write in Java would lose updates; one
SQL statement doesn't:

```sql
UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :damage, 0)
WHERE id = :raidId AND hp_remaining > 0
RETURNING hp_remaining
```

The row lock serialises concurrent hits, and only the one statement that takes the HP to 0 sees
`0` come back, so exactly one hit gets the killing blow and its Aura. A partial unique index
(one `killing_blow` row per raid) makes a second one impossible to save.

- Code: `guild/RaidService.java`.
- Tests: `RaidHitIntegrationTest` (damage per activity, retries, taps).
- In progress: the concurrency test, N threads hitting at once and asserting the final HP and
  exactly one killing blow.

### 3. Timezone-correct daily reset

A player's "day" is their local day. A scheduled job creates each player's habit instances for
their local date and closes the day that ended: Aura for a perfect day, Aura lost for a missed
one. `UNIQUE (habit_id, period_start)` and a unique key on period-based Aura events make reruns
harmless, so the job can run every 15 minutes. Time comes from an injected `Clock`.

- Code: `habit/DailyResetJob.java`, `habit/HabitService.java`, `config/TimeConfig.java`.
- Tests: the generator and completion in `HabitFlowIntegrationTest`, per-habit streaks in
  `StreakIntegrationTest`.
- In progress: tests with fixed clocks around midnight in two time zones.

### 4. Server-authoritative XP

There is no endpoint that grants XP or Aura. Clients submit activities or tap a habit; the
server validates them (caps per activity and per day) and derives the XP. Aura can't be
submitted at all, and the frontend never computes a number: after every action it asks the
server for the status again. Levels and totals are derived from an append-only `xp_event`
ledger, never stored twice.

- Code: `activity/ActivityService.java`, `progression/`.
- Tests: the caps in `ActivityFlowIntegrationTest`, the level curve in `LevelCurveTest`.

### End to end

Two Playwright tests drive a real Chromium against the app on a random port:
`SixtySecondsEndToEndTest` walks the zero-setup path, and `GuildRaidEndToEndTest` has two
players form a guild, with one player's habit showing up as damage on the other's screen.

## How it is put together

| Piece | Where | Why |
| --- | --- | --- |
| Schema | `src/main/resources/db/migration` | Flyway owns the schema; Hibernate only validates it (`ddl-auto: validate`). A merged migration is never edited |
| JPA and SQL | the services | JPA for ordinary CRUD (users, habits, guilds); plain SQL with `JdbcClient` where SQL is the point: the atomic raid update, the streak query (gaps and islands with `ROW_NUMBER()`), the leaderboard (`RANK()`), inserts that must be idempotent (`ON CONFLICT DO NOTHING`) |
| Login | `config/SecurityConfig.java` | Spring form login with a session cookie and CSRF; the pages are served from the same origin, so no JWT. The API answers `401`, pages redirect to the login page |
| Errors | everywhere | RFC 9457 problem details (`application/problem+json`); constraint violations become `409`s instead of racy "does it exist?" checks |
| Time | `config/TimeConfig.java` | One `Clock` bean, so tests can fix "now" |
| Jobs | `habit/DailyResetJob.java`, `guild/WeeklyRaidJob.java` | `@Scheduled`, idempotent, so a rerun changes nothing |
| Frontend | `src/main/resources/static` | Plain HTML and JavaScript modules, no framework or build step. Player input is rendered with `textContent` only (no stored XSS); every player-facing string lives in `js/copy.js` |
| PWA | `manifest.webmanifest`, `sw.js` | The service worker caches only static files; pages and the API always go to the network |
| Tests | `src/test` | Integration tests against real Postgres in Docker (Testcontainers `@ServiceConnection`), Playwright end-to-end tests in `e2e/` |
| Container | `Dockerfile`, `compose.yaml` | Multi-stage build (JDK builds, JRE runs, as a non-root user), layered jar, Postgres with a healthcheck the app waits for |
| CI | `.github/workflows/ci.yml` | `./gradlew build` (all tests, including Testcontainers and Playwright) and `docker build` on every push |

## Roadmap

- A seeded demo user, so `docker compose up` shows a lived-in account right away.
- The open tests above: the parallel retry (story 1), the raid concurrency test (story 2) and
  the midnight clock tests (story 3).
- Performance: generate about a million XP events, run `EXPLAIN ANALYZE` on the status query,
  add the right index, and document the before and after here.
- OpenAPI docs (Swagger UI), screenshots and an architecture diagram.
- Later: one-time quests, weekly habits, and guild notifications.
