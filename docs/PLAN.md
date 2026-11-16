# Overpowered -> portfolio project plan

Status: day 1 done (2026-11-11). **Pivoted on 2026-11-14** from "The System" to Overpowered; the
code is renamed, the GitHub repository is not yet (see `Pivot chores`). Once the project is
built, add it to `Projects` in the owner's profile, not before.

## Why this project

- Goal: a portfolio project that shows **Spring Boot + Docker + PostgreSQL**, the gap between the
  owner's CV and Java backend postings (see `Learning targets` in the owner's profile).
- Budget: **one week** of focused work, of which day 1 is spent. Scope is cut to fit, not
  stretched. The pivot is a re-theme with a sharper thesis, not a restart.
- Chosen because the owner and friends would actually use it, and because it has a reason to
  come back daily.

## The pivot -> what changed and why (2026-11-14)

- **Why:** a straight Solo-Leveling-style tracker already exists and is good enough (MainQuest).
  The owner's complaint about habit apps is the effort: a new note for every habit, constant
  upkeep. Overpowered is the tracker where you **hit the ground running**.
- **Checked on 2026-11-13** (search results only; store pages were not reachable): the RPG habit
  tracker space is crowded and mostly earnest, with every habit created by hand. A few generate
  quests with AI after a questionnaire (IRL Life Quest, Gamified Lives, ASCEND AI, Quest-Forge).
  A few are comedic but not RPGs (Side Eye, MadreMia). Nothing found combines near-zero setup, an
  over-the-top power fantasy and aura as a stat. No habit app named "Overpowered" turned up; that
  was a search, not a trademark check.
- **Be sober:** tone and quest content are copyable, and getting users is the hard part. The
  project is built for the portfolio and for the owner and friends, not to win a market.
- **What changes:** the name, the tone, classes with starter quest packs, the Aura stat, a way
  to flex. Penalty quests are replaced by losing aura.
- **What stays:** the stack, the four backend stories, Strava, the guild raid, the week, and all
  of the day-1 code.

## The pitch

A real-life RPG where you are overpowered from the first minute. Real activities earn XP in
stats; stats level up; quests are waiting for you every day. Three things make it more than
another habit app:

1. **Zero setup.** Register, pick a class, and today's quests already exist. No habit to
   define, no note to write. A quest is cleared with one tap. Tweak the quest list later, when
   you feel like it, not before you are allowed to start.
2. **Zero upkeep where possible.** A finished Strava run arrives by webhook, raises stats and
   clears the matching quest without the player touching the app.
3. **Aura.** A stat nobody can log. It is earned by style (streaks, perfect days, overkill,
   killing blows), lost by skipping a day, and exists to be flexed on the guild leaderboard.
   The guild still fights a weekly raid boss together.

The thesis is testable: **from the register page to a first cleared quest in under 60 seconds,
typing nothing but a username and a password.** One Playwright test asserts exactly that path.

### Tone

Ironically and unironically edgy: over the top, but consistent. The reference is the humour of
the Magicka games mixed with RPG classes and a power fantasy. Vibe only: **no names, art, text,
spells or characters from Magicka, Solo Leveling or any other work.** Everything is the owner's
own invention.

Working rules, the owner's to rewrite:

- The narrator is deadly serious about trivial things and never breaks character.
- The power fantasy is real. The joke is on the genre, never on the player or their effort.
- One voice and one glossary everywhere: quests, classes, bosses, errors, empty states.
- Player-facing text lives in two places only, so the tone can be edited without touching
  logic: seed rows in migrations (classes, quests, bosses) and one `static/js/copy.js`.

### "Why Spring Boot?" -> the interview answer

"I'm targeting Java backend roles, and the domain is a standard backend one: the server is the
authority on XP, it ingests third-party webhooks idempotently, runs timezone-aware scheduled
jobs, and keeps a relational ledger with concurrent writes." Similar apps run on other stacks
(Habitica: Node.js + Express + MongoDB; Strava: Rails moving to Scala services), so the stack
is a choice, not a necessity. Say so if asked.

## The four stories the project exists to tell

These are what the README and the interviews are about. Every one has a test that proves it.
The pivot keeps all four and gives two of them more to do.

1. **Idempotent ingestion.** Strava can deliver the same webhook twice. Events go into an inbox
   table first, then get processed; `UNIQUE (source, external_id)` on activities and
   `UNIQUE (activity_id, stat)` on XP events make a duplicate a no-op, not double XP.
   Test: deliver the same event twice, assert XP once.
2. **Atomic raid damage.** Many members hit the same boss at once. Read-modify-write in Java
   loses updates; a single
   `UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :dmg, 0) WHERE id = :id AND hp_remaining > 0 RETURNING hp_remaining`
   does not, and exactly one hit gets the killing blow (and the aura for it).
   Test: N threads hitting at once, assert final HP and exactly one killing blow.
3. **Timezone-correct daily reset.** A "day" is the user's local day. An hourly job creates quest
   instances for users whose local midnight has passed, and closes the day that ended: aura for
   a perfect day or a streak milestone, aura lost for a missed one.
   `UNIQUE (user_id, template_id, period_start)` on instances and a unique key on period-based
   aura events make reruns harmless. The same generator runs once at registration, which is why
   a new player has quests immediately. Time comes from an injected `Clock` bean.
   Test: fixed clocks around midnight in two timezones; run the job twice, assert one set of
   quests and one aura event.
4. **Server-authoritative XP.** There is no endpoint that grants XP or aura. Clients submit
   activities or say "I cleared this quest"; the server validates (caps on manual duration,
   distance and daily totals) and derives the XP. Aura cannot be submitted at all; it is only
   ever derived. This matters more now that players compare numbers.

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

Names are a starting point, not a contract. V1 is applied and pushed, so it is never edited;
everything new goes in V2 and later.

| Table | Key columns and constraints |
| --- | --- |
| `app_user` (V1) | id, username UNIQUE, password_hash (BCrypt), display_name, timezone (IANA), created_at; **add** class_code -> `player_class` |
| `stat` (V1) | code PK (STR, AGI, VIT, INT, ART), name; **add** the row `AURA` |
| `activity_type`, `activity_type_stat` (V1) | code PK, name, unit; XP per unit per stat. No row ever maps an activity to AURA |
| `player_class` | code PK, name, tagline. A class is a starter pack and a flavour, not a restriction |
| `quest_template` | id, title, frequency (DAILY for v1), activity type + threshold (the amount one tap logs), reward |
| `class_starter_quest` | class_code, template_id; `PRIMARY KEY (class_code, template_id)` |
| `user_quest` | user_id, template_id, active; `PRIMARY KEY (user_id, template_id)`. Copied from the class pack at registration; this is what the player tweaks later |
| `quest_instance` | id, user_id, template_id, period_start, status (OPEN / DONE / FAILED), completed_at; `UNIQUE (user_id, template_id, period_start)` |
| `activity` | id, user_id, type, source (MANUAL / STRAVA), external_id, started_at, duration, distance, raw JSONB; `UNIQUE (source, external_id)` |
| `xp_event` | append-only ledger: id, user_id, stat, amount, reason, activity_id, quest_instance_id, period_start, created_at; `UNIQUE (activity_id, stat)`; a partial unique index on `(user_id, reason, period_start)` for period-based aura events; `CHECK (amount > 0 OR stat = 'AURA')` |
| `guild`, `guild_member` | invite_code UNIQUE; one guild per user for v1 (`PRIMARY KEY (user_id)` on membership) |
| `raid` | id, guild_id, week_start, boss_name, max_hp, hp_remaining `CHECK (hp_remaining >= 0)`, status; `UNIQUE (guild_id, week_start)` |
| `raid_hit` | raid_id, activity_id, user_id, damage, killing_blow; `UNIQUE (raid_id, activity_id)` |
| `strava_connection` | user_id PK, athlete_id UNIQUE, access_token, refresh_token, expires_at |
| `webhook_inbox` | id, received_at, payload JSONB, processed_at, error |

Levels and aura totals are derived from the ledger, never stored as a second source of truth.
The XP curve, the class packs and the aura numbers are game design: placeholder values, tuned
by playing.

### Aura rules -> placeholder, the owner's to tune

| Event | Aura | Written by |
| --- | --- | --- |
| Perfect day: every quest of the day cleared | + | daily close (story 3) |
| Streak milestone: 3, 7, 14, 30 days | + | daily close |
| Overkill: an activity at twice the quest's threshold or more | + | activity insert |
| Killing blow on the raid boss | + | raid hit (story 2) |
| Missed day: no quest cleared | - | daily close |

## API sketch

- `GET /api/classes` (public, for the register page), `POST /api/auth/register` now takes a
  `classCode`; form login with session cookie + CSRF (same-origin PWA, no JWT needed)
- `GET /api/me/status` -> the status window: class, level per stat, XP to next level, aura,
  today's quests, streak, current raid
- `POST /api/quests/{instanceId}/complete` -> the one tap: the server logs an activity with the
  template's amount and derives the XP
- `POST /api/activities`, `GET /api/activities` -> for anything that is not a quest
- `GET /api/quests?period=today`
- `GET /api/me/quests`, `PATCH /api/me/quests/{templateId}` (switch a quest on or off),
  `GET /api/quest-templates` (the catalogue to add from)
- `POST /api/guilds`, `POST /api/guilds/join` (invite code), `GET /api/guilds/{id}/raid`,
  `GET /api/guilds/{id}/leaderboard` (aura ranking: the flex)
- `GET /strava/webhook` (validation), `POST /strava/webhook` (store in inbox, return 200 fast)
- Strava connect via Spring Security's OAuth2 client
- `/actuator/health`, `/swagger-ui.html`

## Day plan

Day 1 is done. The pivot adds about half a day (chores below, classes, aura), paid for by
dropping penalty quests and weekly quests from v1.

### Pivot chores -> before day 2's feature work

- ✅ Rename in code (2026-11-14): package `io.github.vojtechjanku.overpowered`,
  `OverpoweredApplication`, `rootProject.name`, `spring.application.name`, page titles and
  headings, README, the database name in `.env.example`.
- Rename the GitHub repository (the owner, in Settings); GitHub redirects the old URL.
- V2 migration: the `AURA` stat, `player_class` with its rows, `app_user.class_code`.
- Register page and `RegistrationRequest`: pick a class.

| Day | Build | Done when |
| --- | --- | --- |
| 1 ✅ | Skeleton: Gradle project, compose with Postgres, Flyway V1 (users, stats, activity types), register + login, Dockerfile, CI | `docker compose up` serves a login page; CI green with one Testcontainers test |
| 2 | Pivot chores. Activities, XP ledger, levels, `GET /api/me/status`, server-side validation | unit tests on XP and level maths; integration test from activity to status |
| 3 | Quests: templates, class starter packs -> `user_quest`, generator (at registration and hourly; timezone, idempotent), one-tap completion, completion on activity insert, daily close with aura events, streak (gaps-and-islands SQL) | Clock-based tests around midnight in two zones pass; a new user has quests right after registering |
| 4 | Strava: OAuth connect, token refresh, webhook validation + inbox, async processing, activity mapping | WireMock tests incl. duplicate delivery; one real run of the owner's arrives through a tunnel |
| 5 | Guild + raid: create/join, weekly raid, atomic damage, killing blow (+aura), weekly resolution job, aura leaderboard | concurrency test passes |
| 6 | Frontend: class pick, status window, quests with one-tap clear, quest on/off, raid HP bar, leaderboard; a tone pass over all copy; installable PWA | the 60-second Playwright test passes, plus one more |
| 7 | Presentation: seed-data generator, `EXPLAIN ANALYZE` story, OpenAPI, README, screenshots | the definition of done below holds |

**If behind, cut in this order:** notifications, PWA install, adding quests from the catalogue
(keep on/off), overkill aura, streak milestones (keep perfect day and missed day), real-Strava
tunnel (keep the WireMock tests). **Never cut:** the four stories' tests, the 60-second test,
compose, CI, README.

**Stretch, only after done:** weekly quests, a shareable flex card, titles earned from aura,
notifications to the guild (Discord or Telegram webhook -> whichever the friends use), GitHub
push -> INT, ShedLock, hosting.

## Definition of done

- `git clone`, `cp .env.example .env`, `docker compose up` -> app on localhost with a seeded
  demo user, no other steps
- a new player goes from the register page to a first cleared quest in under 60 seconds, typing
  only a username and a password (Playwright)
- CI green, badge in the README
- tests cover the four stories
- README: what it is, how to run, an architecture diagram, the four stories with links to their
  tests, the `EXPLAIN ANALYZE` before and after, why JPA here and SQL there
- the owner can explain every design choice and every line in an interview

## Open decisions

Settled:

- Name: **Overpowered** (2026-11-14; was "The System", settled 2026-11-11)
- **Who writes the code** (settled 2026-11-11): **Claude scaffolds, the owner extends.** Claude
  wrote the day-1 skeleton and walked through it. From day 2 the owner writes the core (XP
  ledger, quests, Strava ingestion, raid) and Claude reviews, explains Spring idioms and points
  at the right tool, without writing the feature for them. The four stories must be the owner's
  own code.

Open:

- GitHub repo name after the rename `[?]` (e.g. `Overpowered`); the Java package is
  `io.github.vojtechjanku.overpowered`
- The classes `[?]`: how many, their names and taglines, and each one's starter pack of three to
  five daily quests. The activity types so far are run, capoeira, cello and study.
- Whether a player can change class later, and what happens to their quest list `[?]`
- Aura numbers, and whether total aura can drop below zero `[?]`
- Stat set beyond AURA, XP curve, activity-to-stat mapping `[?]` -> placeholders until played with
- The glossary and flavour text: quest titles, boss names, what a guild is called `[?]` -> the
  owner's own invention
- Notification channel `[?]` -> what the friends actually use
- Hosting `[?]` -> only needed for a permanent public webhook URL; a tunnel covers the demo
