# The System -> portfolio project plan

Status: day 1 done (2026-11-11). Copied from the owner's career notes; this copy is the one to
work from. Once the project is built, add it to `Projects` in the owner's profile, not before.

## Why this project

- Goal: a portfolio project that shows **Spring Boot + Docker + PostgreSQL**, the gap between the
  owner's CV and Java backend postings (see `Learning targets` in the owner's profile).
- Budget: **one week** of focused work. Scope is cut to fit, not stretched.
- Chosen over 24 other ideas because the owner and friends would actually use it, and because it
  has a reason to come back daily.

## The pitch

A real-life RPG in the Solo-Leveling "System" style (genre only: no names, art or text from that
work). Real activities earn XP in stats; stats level up; daily quests appear and must be
cleared; a missed day brings a penalty quest. Two things make it more than a phone habit app:

1. **Automatic logging.** A finished Strava run arrives by webhook and raises STR/VIT without the
   owner typing anything. Manual logging covers the rest (cello, capoeira, study).
2. **Guild raid.** Friends form a guild; each week a boss appears with an HP pool; every member's
   activity deals damage; kill it by Sunday or the guild fails together.

### "Why Spring Boot?" -> the interview answer

"I'm targeting Java backend roles, and the domain is a standard backend one: the server is the
authority on XP, it ingests third-party webhooks idempotently, runs timezone-aware scheduled
jobs, and keeps a relational ledger with concurrent writes." Similar apps run on other stacks
(Habitica: Node.js + Express + MongoDB; Strava: Rails moving to Scala services), so the stack
is a choice, not a necessity. Say so if asked.

## The four stories the project exists to tell

These are what the README and the interviews are about. Every one has a test that proves it.

1. **Idempotent ingestion.** Strava can deliver the same webhook twice. Events go into an inbox
   table first, then get processed; `UNIQUE (source, external_id)` on activities and
   `UNIQUE (activity_id, stat)` on XP events make a duplicate a no-op, not double XP.
   Test: deliver the same event twice, assert XP once.
2. **Atomic raid damage.** Many members hit the same boss at once. Read-modify-write in Java
   loses updates; a single
   `UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :dmg, 0) WHERE id = :id AND hp_remaining > 0 RETURNING hp_remaining`
   does not, and exactly one hit gets the killing blow.
   Test: N threads hitting at once, assert final HP and exactly one killing blow.
3. **Timezone-correct daily reset.** A "day" is the user's local day. An hourly job creates quest
   instances for users whose local midnight has passed; `UNIQUE (user_id, template_id, period_start)`
   makes reruns harmless. Time comes from an injected `Clock` bean.
   Test: fixed clocks around midnight in two timezones.
4. **Server-authoritative XP.** There is no endpoint that grants XP. Clients submit activities;
   the server validates them (caps on manual duration and distance) and derives XP.

Bonus fifth story, for the README: generate ~1M XP events of seed data, run `EXPLAIN ANALYZE`
on the status-window query, add the right index, show before and after. It mirrors the
SureTax performance find at NetSuite.

## Stack

Confirmed on day 1 (2026-11-11): Java 25, Spring Boot 4.1.2 (Spring Framework 7.0, Security 7.1,
Hibernate 7.4), Gradle 9.9.1 with Kotlin DSL, Flyway 12.4, Testcontainers 2.0.5, PostgreSQL 18.

- Java 25 (LTS), Spring Boot 4.x, **Gradle** (the owner used it daily at NetSuite)
- Spring Web, Spring Data JPA, Validation, Spring Security (form login + OAuth2 client),
  Actuator, springdoc-openapi (Swagger UI)
- PostgreSQL 17 or 18, **Flyway** migrations (no `ddl-auto` beyond `validate`)
- Testcontainers (`@ServiceConnection`), JUnit 5, WireMock for the Strava API, a couple of
  Playwright end-to-end tests (the owner has used Playwright)
- Docker: multi-stage `Dockerfile`, `compose.yaml` with app + Postgres (volume, healthcheck,
  `depends_on: service_healthy`); `spring-boot-docker-compose` for local dev
- Frontend: plain JavaScript PWA served from `src/main/resources/static` -> no framework, as in
  WeaveMeAlone. Keep it small; the week is for the backend.
- CI: GitHub Actions running `./gradlew build` (Testcontainers works on ubuntu runners) and
  `docker build`

Use JPA for the ordinary CRUD and plain SQL (`JdbcClient` or native queries) where SQL is the
point: the raid update, the streak query, the status-window aggregate. Say why in the README.

## Strava -> facts to know before day 4

From developers.strava.com (checked 2026-11-11; recheck, the API changes):

- **New apps start in single-player mode**: only the developer's own account can connect.
  Raising capacity needs a review by Strava, and reports suggest it can take a long time.
  So **login must not depend on Strava**: local accounts, with Strava as an optional
  "connect" for the owner. Friends log manually unless capacity is raised.
- One webhook subscription per app; it covers every athlete who authorised the app.
- Subscribing needs a **publicly reachable HTTPS callback**: Strava sends a GET with
  `hub.challenge` and `hub.verify_token`, and the app echoes the challenge back. Locally, use a
  tunnel (e.g. a `cloudflared` service under a compose profile).
- The webhook only carries IDs; the app then fetches the activity with the athlete's token.
  Access tokens are short-lived -> store the refresh token and refresh before calling.
- Default rate limits were 200 requests / 15 min and 2,000 / day.
- Client ID and secret go in `.env` (gitignored), with a committed `.env.example`. Never commit
  a secret.

## Data model (Flyway V1..Vn)

Names are a starting point, not a contract.

| Table | Key columns and constraints |
| --- | --- |
| `app_user` | id, username UNIQUE, password_hash (BCrypt), display_name, timezone (IANA), created_at |
| `stat` | code PK (e.g. STR, AGI, VIT, INT, ART), name |
| `activity_type` | code PK, name, unit, how it maps to stats and XP (start simple: XP per unit per stat) |
| `activity` | id, user_id, type, source (MANUAL / STRAVA), external_id, started_at, duration, distance, raw JSONB; `UNIQUE (source, external_id)` |
| `xp_event` | append-only ledger: id, user_id, stat, amount, reason, activity_id, quest_instance_id, created_at; `UNIQUE (activity_id, stat)` |
| `quest_template` | id, title, frequency (DAILY / WEEKLY), condition (activity type + threshold), reward, is_penalty |
| `quest_instance` | id, user_id, template_id, period_start, status (OPEN / DONE / FAILED), completed_at; `UNIQUE (user_id, template_id, period_start)` |
| `guild`, `guild_member` | invite_code UNIQUE; one guild per user for v1 (`PRIMARY KEY (user_id)` on membership) |
| `raid` | id, guild_id, week_start, boss_name, max_hp, hp_remaining `CHECK (hp_remaining >= 0)`, status; `UNIQUE (guild_id, week_start)` |
| `raid_hit` | raid_id, activity_id, user_id, damage, killing_blow; `UNIQUE (raid_id, activity_id)` |
| `strava_connection` | user_id PK, athlete_id UNIQUE, access_token, refresh_token, expires_at |
| `webhook_inbox` | id, received_at, payload JSONB, processed_at, error |

Levels are derived from the ledger, never stored as a second source of truth. The XP curve and
the activity-to-stat mapping are game design: placeholder values, tuned by playing.

## API sketch

- `POST /api/auth/register`, form login with session cookie + CSRF (same-origin PWA, no JWT
  needed)
- `GET /api/me/status` -> the status window: level per stat, XP to next level, today's quests,
  streak, current raid
- `POST /api/activities`, `GET /api/activities`
- `GET /api/quests?period=today`
- `POST /api/guilds`, `POST /api/guilds/join` (invite code), `GET /api/guilds/{id}/raid`
- `GET /strava/webhook` (validation), `POST /strava/webhook` (store in inbox, return 200 fast)
- Strava connect via Spring Security's OAuth2 client
- `/actuator/health`, `/swagger-ui.html`

## Day plan

| Day | Build | Done when |
| --- | --- | --- |
| 1 | Skeleton: Gradle project, compose with Postgres, Flyway V1 (users, stats, activity types), register + login, Dockerfile, CI | `docker compose up` serves a login page; CI green with one Testcontainers test |
| 2 | Activities, XP ledger, levels, `GET /api/me/status`, server-side validation | unit tests on XP and level maths; integration test from activity to status |
| 3 | Quests: templates, hourly generator (timezone, idempotent), completion on activity insert, penalty quest, streak (gaps-and-islands SQL) | Clock-based tests around midnight in two zones pass |
| 4 | Strava: OAuth connect, token refresh, webhook validation + inbox, async processing, activity mapping | WireMock tests incl. duplicate delivery; one real run of the owner's arrives through a tunnel |
| 5 | Guild + raid: create/join, weekly raid, atomic damage, killing blow, weekly resolution job (loot XP or failure) | concurrency test passes |
| 6 | Frontend: status window, quests, log form, raid HP bar; installable PWA | one or two Playwright tests pass |
| 7 | Presentation: seed-data generator, `EXPLAIN ANALYZE` story, OpenAPI, README, screenshots | the definition of done below holds |

**If behind, cut in this order:** notifications, PWA install, weekly quests, penalty quests,
real-Strava tunnel (keep the WireMock tests). **Never cut:** the four stories' tests, compose,
CI, README.

**Stretch, only after done:** notifications to the guild (Discord or Telegram webhook ->
whichever the friends use), GitHub push -> INT, titles and achievements, ShedLock, hosting.

## Definition of done

- `git clone`, `cp .env.example .env`, `docker compose up` -> app on localhost with a seeded
  demo user, no other steps
- CI green, badge in the README
- tests cover the four stories
- README: what it is, how to run, an architecture diagram, the four stories with links to their
  tests, the `EXPLAIN ANALYZE` before and after, why JPA here and SQL there
- the owner can explain every design choice and every line in an interview

## Open decisions -> settle at the start of the build session

- Final name and GitHub repo name: **The System**, `Vojtech-Janku/The-System` (settled 2026-11-11)
- **Who writes the code** (settled 2026-11-11): **Claude scaffolds, the owner extends.** Claude
  wrote the day-1 skeleton and walked through it. From day 2 the owner writes the core (XP
  ledger, quests, Strava ingestion, raid) and Claude reviews, explains Spring idioms and points
  at the right tool, without writing the feature for them. The four stories must be the owner's
  own code.
- Stat set, XP curve, activity-to-stat mapping `[?]` -> placeholders until played with
- Boss names and flavour text `[?]` -> the owner's own invention
- Notification channel `[?]` -> what the friends actually use
- Hosting `[?]` -> only needed for a permanent public webhook URL; a tunnel covers the demo
