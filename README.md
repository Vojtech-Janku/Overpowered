# Overpowered

[![CI](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml/badge.svg)](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml)

A real-life RPG habit tracker you can start using in under a minute. Register with a username
and a password, pick a class, press **Start**, and today's habits are already waiting, with no
habit to define and no note to write. Real activities (runs, practice, study) earn XP in stats,
stats level up, style earns **Aura**, and a guild of friends fights a weekly raid boss together.

Built with **Java 25, Spring Boot 4, PostgreSQL 18, Flyway, Docker and Testcontainers**, with a
plain-JavaScript installable web app as the frontend.

<p>
  <img src="docs/screenshots/register.png" width="32%" alt="Registration: a username, a password and a class">
  <img src="docs/screenshots/status.png" width="32%" alt="The status window: aura, stats and today's habits">
  <img src="docs/screenshots/guild.png" width="32%" alt="The guild page: the weekly boss and the aura leaderboard">
</p>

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

Open <http://localhost:8080> and log in as **`demo`** with the password **`demo123`**: a player
with two weeks of history, a guild, and today's habits left for you to check off. Or register
your own.

The demo players come from the `demo` Spring profile, which only `compose.yaml` switches on.

## Develop

Needs JDK 25 and Docker (Testcontainers starts Postgres for the tests).

```bash
./gradlew bootRun   # starts Postgres from compose.yaml by itself, then the app on :8080
./gradlew build     # compiles and runs every test, end-to-end tests included
```

The first build downloads the Chromium that the end-to-end tests drive (`playwrightInstall`).

While the app runs, **Swagger UI** documents the API at <http://localhost:8080/swagger-ui.html>.
The docs are public, the API is not: log in to the app first, then "Try it out" works for the
`GET` requests. The others also need a CSRF token, from `GET /api/auth/csrf`.

`./gradlew screenshots` retakes the pictures above.

## The engineering stories

The domain is small on purpose, so the interesting part is how the backend stays correct under
retries, concurrency and time zones.

### 1. Idempotent submission

A phone on a bad connection retries, and a player double-taps. Every activity carries a
`clientRequestId`, a UUID the client makes once per submission and reuses on a retry.
`UNIQUE (user_id, client_request_id)` on activities and a unique key on XP events make a repeat
a no-op: the server answers `200` with the original activity instead of `201`, and XP is paid
once. It's the same idea as the `Idempotency-Key` header in payment APIs.

Two identical requests at the same moment would both find nothing and both insert. So logging
an activity first locks the player's row (`SELECT ... FOR UPDATE`): the second request waits for
the first to commit, and then finds its activity.

- Code: [`ActivityService`](src/main/java/io/github/vojtechjanku/overpowered/activity/ActivityService.java);
  the client half is the "Log activity" form in
  [`index.html`](src/main/resources/static/index.html), which keeps the id until the server
  confirms it.
- Tests: a retry returns the original and pays once in
  [`ActivityFlowIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/activity/ActivityFlowIntegrationTest.java),
  and hits the boss once in
  [`RaidHitIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/guild/RaidHitIntegrationTest.java).
  Eight identical requests at once still create one activity in
  [`ActivityRaceIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/activity/ActivityRaceIntegrationTest.java).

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

- Code: [`RaidService`](src/main/java/io/github/vojtechjanku/overpowered/guild/RaidService.java).
- Tests: [`RaidConcurrencyIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/guild/RaidConcurrencyIntegrationTest.java)
  has eight players hit at once. No damage is lost, and a boss that dies takes exactly one
  killing blow.

### 3. Timezone-correct daily reset

A player's "day" is their local day. A scheduled job creates each player's habit instances for
their local date and closes the day that ended: Aura for a perfect day, Aura lost for a missed
one. `UNIQUE (habit_id, period_start)` and a unique key on period-based Aura events make reruns
harmless, so the job can run every 15 minutes. Time comes from an injected `Clock`.

- Code: [`DailyResetJob`](src/main/java/io/github/vojtechjanku/overpowered/habit/DailyResetJob.java),
  [`HabitService`](src/main/java/io/github/vojtechjanku/overpowered/habit/HabitService.java),
  [`TimeConfig`](src/main/java/io/github/vojtechjanku/overpowered/config/TimeConfig.java).
- Tests: creating and completing habits in
  [`HabitFlowIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/habit/HabitFlowIntegrationTest.java),
  streaks in
  [`StreakIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/habit/StreakIntegrationTest.java).
  [`DailyResetIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/habit/DailyResetIntegrationTest.java) moves the clock past
  midnight in Prague while it is still evening in New York, and runs the job twice.

### 4. Server-authoritative XP

There is no endpoint that grants XP or Aura. Clients submit activities or tap a habit; the
server validates them (caps per activity and per day) and derives the XP. Aura can't be
submitted at all, and the frontend never computes a number: after every action it asks the
server for the status again. Levels and totals are derived from an append-only `xp_event`
ledger, never stored twice.

- Code: [`ActivityService`](src/main/java/io/github/vojtechjanku/overpowered/activity/ActivityService.java),
  [`StatusService`](src/main/java/io/github/vojtechjanku/overpowered/progression/StatusService.java),
  [`LevelCurve`](src/main/java/io/github/vojtechjanku/overpowered/progression/LevelCurve.java).
- Tests: the caps in
  [`ActivityFlowIntegrationTest`](src/test/java/io/github/vojtechjanku/overpowered/activity/ActivityFlowIntegrationTest.java),
  the level curve in
  [`LevelCurveTest`](src/test/java/io/github/vojtechjanku/overpowered/progression/LevelCurveTest.java).

### End to end

Two Playwright tests drive a real Chromium against the app on a random port:
[`SixtySecondsEndToEndTest`](src/test/java/io/github/vojtechjanku/overpowered/e2e/SixtySecondsEndToEndTest.java)
walks the zero-setup path, and
[`GuildRaidEndToEndTest`](src/test/java/io/github/vojtechjanku/overpowered/e2e/GuildRaidEndToEndTest.java)
has two players form a guild, with one player's habit showing up as damage on the other's screen.

## Performance: one index

The status window adds up a player's XP from the ledger every time it opens. To see how that
holds up, [`perf/seed.sql`](perf/seed.sql) creates 2,000 players with 500 XP events each, a
million rows. `EXPLAIN (ANALYZE, BUFFERS)` on the status query for one of those players:

| | Before | After |
| --- | --- | --- |
| How it reads `xp_event` | `Parallel Seq Scan` | `Index Only Scan` |
| Rows read and thrown away | about 1,000,000 | 0 |
| 8 KB pages, whole query | 10,316 | **10** |
| Execution time, on a laptop | 42 ms | **4.7 ms** |

No index started with `user_id`, so finding 500 rows meant reading the whole table. (Postgres
doesn't index a foreign key by itself.) The fix is one index, in
[`V6`](src/main/resources/db/migration/V6__xp_event_user_stat_index.sql):

```sql
CREATE INDEX xp_event_user_stat ON xp_event (user_id, stat) INCLUDE (amount);
```

- **`user_id` first** puts one player's events side by side.
- **`stat` second** also suits the leaderboard, which reads only the `AURA` events.
- **`INCLUDE (amount)`** puts everything the query needs into the index, so Postgres doesn't
  visit the table at all (`Heap Fetches: 0`).

The price is some disk space and one more index entry for every XP event written.

## How it is put together

```mermaid
flowchart TB
    subgraph browser["Browser"]
        pages["Pages in plain JavaScript<br/>+ service worker"]
    end
    subgraph app["Spring Boot"]
        security["Security filter chain<br/>session, CSRF"]
        controllers["Controllers<br/>JSON API"]
        services["Services<br/>the rules and the transactions"]
        data["JPA for CRUD<br/>JdbcClient for SQL"]
        jobs["Scheduled jobs<br/>daily reset, weekly raid"]
        clock["Clock"]
    end
    db[("PostgreSQL")]
    flyway["Flyway migrations"]

    pages -->|"HTTP"| security --> controllers --> services --> data --> db
    jobs --> services
    clock -.->|"now"| services
    flyway -.->|"owns the schema"| db
```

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

- One-time quests, weekly habits, and guild notifications.
