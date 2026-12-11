# Overpowered -> portfolio project plan

Status: day 1 done (2026-11-11); day 2 done (2026-11-23) except step 9 of [day-2.md](day-2.md)
(the concurrent-retry race and its test), left for later; day 3 done (2026-11-29) except step 10 of
[day-3.md](day-3.md) (the clock tests, left as practice; one solution is in commit `d3876e3`): per-habit streaks, streak milestones not built (they need a key change,
noted in step 12); day 5 built (2026-12-02), steps 1 to 7 and 9 to 11 of [day-5.md](day-5.md):
guilds, the weekly raid with the atomic hit and killing blow, the weekly job, the aura
leaderboard, the raid in the status. Left for later: step 8 (story 2's concurrency test) and
step 12 (the other day-5 tests); day 6 done (2026-12-03), steps 1 to 15 of [day-6.md](day-6.md),
**the MVP**: the frontend (register with a username and password only, class cards, starter
pick, status window, one-tap check-off, a free "Log activity" form with story 1's retry,
habits on/off and your own, the guild page with the raid and leaderboard), `copy.js`, an
installable PWA, and the 60-second and guild Playwright tests, green on CI. Built by Claude to
ship the MVP fast; what to study is under "Study later" in day-6.md. Left for later: the tone
pass writing (step 10, placeholder wording for now) and the owner tasks under "Your tasks" in
day-6.md; day 7 built (2026-12-11), steps 2 to 11: tests for all four stories, including the ones
left for later above (the retry race, the raid concurrency, the midnight clocks), the index on
`xp_event` with its before and after, the demo player, Swagger UI, and the README. Left: the
fresh-clone check and the merge (step 12). **Pivoted on 2026-11-14** from "The System" to Overpowered;
the code and the GitHub repository are renamed. Once the project is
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
- **Be sober:** tone and habit content are copyable, and getting users is the hard part. The
  project is built for the portfolio and for the owner and friends, not to win a market.
- **What changes:** the name, the tone, classes with starter habit packs, the Aura stat, a way
  to flex. Penalty quests are replaced by losing aura.
- **What stays:** the stack, the four backend stories, the guild raid, the week, and all of the
  day-1 code.
- **Strava dropped (2026-11-19):** the owner decided against connecting Strava. Day 4 is gone,
  story 1 now comes from retried submissions instead of webhooks, and every activity is logged
  in the app.

## The pitch

A real-life RPG where you are overpowered from the first minute. Real activities earn XP in
stats; stats level up; habits are waiting for you every day. Two things make it more than
another habit app:

1. **Zero setup.** Register, pick a class, press "Start" on the class's pre-ticked starter
   habits, and today's habits exist. No habit to define, no note to write. A habit is checked off with one tap. Tweak the habit list later, when
   you feel like it, not before you are allowed to start.
2. **Aura.** A stat nobody can log. It is earned by style (streaks, perfect days, overkill,
   killing blows), lost by skipping a day, and exists to be flexed on the guild leaderboard.
   The guild still fights a weekly raid boss together.

The thesis is testable: **from the register page to a first checked-off habit in under 60 seconds,
typing nothing but a username and a password.** One Playwright test asserts exactly that path.

### Glossary (the owner's, 2026-11-21)

| Term | Meaning | Example | In the schema |
| --- | --- | --- | --- |
| **Habit** | a recurring goal: daily in v1, weekly later | "run 2 km every day" | `starter_habit`, `habit`, `habit_instance` |
| **Quest** | a one-time goal | "run your first 10 km" | not in v1 (stretch) |
| **Activity** | a record of something the player did, in real-world units | "ran 5.3 km at 07:40" | `activity` |
| **XP event** | what the player earned, per stat, and why | "+50 VIT, source ACTIVITY" | `xp_event` |

Habits and quests are goals; an activity is the evidence. One activity can count towards several
goals at once. Penalty quests (dropped at the pivot) keep their old name in the history above.

### Tone

Ironically and unironically edgy: over the top, but consistent. The reference is the humour of
the Magicka games mixed with RPG classes and a power fantasy. Vibe only: **no names, art, text,
spells or characters from Magicka, Solo Leveling or any other work.** Everything is the owner's
own invention.

Working rules, the owner's to rewrite:

- The narrator is deadly serious about trivial things and never breaks character.
- The power fantasy is real. The joke is on the genre, never on the player or their effort.
- One voice and one glossary everywhere: habits, classes, bosses, errors, empty states.
- Player-facing text lives in two places only, so the tone can be edited without touching
  logic: seed rows in migrations (classes, habits, bosses) and one `static/js/copy.js`.

### "Why Spring Boot?" -> the interview answer

"I'm targeting Java backend roles, and the domain is a standard backend one: the server is the
authority on XP, it accepts retried submissions idempotently, runs timezone-aware scheduled
jobs, and keeps a relational ledger with concurrent writes." Similar apps run on other stacks
(Habitica: Node.js + Express + MongoDB), so the stack is a choice, not a necessity. Say so if asked.

## The four stories the project exists to tell

These are what the README and the interviews are about. Every one has a test that proves it.
The pivot keeps all four and gives two of them more to do.

1. **Idempotent submission.** A phone on a bad connection retries, and a player double-taps.
   The client sends a `client_request_id` (a UUID made once per submission) with every
   activity; `UNIQUE (user_id, client_request_id)` on activities and `UNIQUE (activity_id, stat)`
   on XP events make a repeat a no-op that returns the original activity, not double XP. The
   same idea as `Idempotency-Key` in payment APIs.
   Test: submit the same request twice, assert one activity and XP once.
2. **Atomic raid damage.** Many members hit the same boss at once. Read-modify-write in Java
   loses updates; a single
   `UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :dmg, 0) WHERE id = :id AND hp_remaining > 0 RETURNING hp_remaining`
   does not, and exactly one hit gets the killing blow (and the aura for it).
   Test: N threads hitting at once, assert final HP and exactly one killing blow.
3. **Timezone-correct daily reset.** A "day" is the user's local day. An hourly job creates habit
   instances for users whose local midnight has passed, and closes the day that ended: aura for
   a perfect day or a streak milestone, aura lost for a missed one.
   `UNIQUE (habit_id, period_start)` on instances and a unique key on period-based
   aura events make reruns harmless. The same generator runs when a player adds habits, which is why
   a new player has habits immediately. Time comes from an injected `Clock` bean.
   Test: fixed clocks around midnight in two timezones; run the job twice, assert one set of
   habit instances and one aura event.
4. **Server-authoritative XP.** There is no endpoint that grants XP or aura. Clients submit
   activities or say "I checked off this habit"; the server validates (caps on the amount per
   activity and per day) and derives the XP. Aura cannot be submitted at all; it is only
   ever derived. This matters more now that players compare numbers.

Bonus fifth story, for the README: generate ~1M XP events of seed data, run `EXPLAIN ANALYZE`
on the status-window query, add the right index, show before and after. It mirrors the
SureTax performance find at NetSuite.

## Stack

Confirmed on day 1 (2026-11-11): Java 25, Spring Boot 4.1.2 (Spring Framework 7.0, Security 7.1,
Hibernate 7.4), Gradle 9.9.1 with Kotlin DSL, Flyway 12.4, Testcontainers 2.0.5, PostgreSQL 18.

- Java 25 (LTS), Spring Boot 4.x, **Gradle** (the owner used it daily at NetSuite)
- Spring Web, Spring Data JPA, Validation, Spring Security (form login),
  Actuator, springdoc-openapi (Swagger UI)
- PostgreSQL 17 or 18, **Flyway** migrations (no `ddl-auto` beyond `validate`)
- Testcontainers (`@ServiceConnection`), JUnit 5, a couple of Playwright end-to-end tests (the owner has used Playwright)
- Docker: multi-stage `Dockerfile`, `compose.yaml` with app + Postgres (volume, healthcheck,
  `depends_on: service_healthy`); `spring-boot-docker-compose` for local dev
- Frontend: plain JavaScript PWA served from `src/main/resources/static` -> no framework, as in
  WeaveMeAlone. Keep it small; the week is for the backend.
- CI: GitHub Actions running `./gradlew build` (Testcontainers works on ubuntu runners) and
  `docker build`

Use JPA for the ordinary CRUD and plain SQL (`JdbcClient` or native queries) where SQL is the
point: the raid update, the streak query, the status-window aggregate. Say why in the README.

## Data model (Flyway V1..Vn)

Names are a starting point, not a contract. V1 is applied and pushed, so it is never edited;
everything new goes in V2 and later.

| Table | Key columns and constraints |
| --- | --- |
| `app_user` (V1) | id, username UNIQUE, password_hash (BCrypt), display_name, timezone (IANA), created_at; **add** class_code -> `player_class` |
| `stat` (V1, V1.1) | code PK (STR, VIT, INT, DEX, CHA; V1.1 replaced AGI and ART), name; **add** the row `AURA` |
| `activity_type`, `activity_type_stat` (V1) | code PK, name, unit; XP per unit per stat. No row ever maps an activity to AURA |
| `player_class` | code PK, name, tagline. A class is a starter pack and a flavour, not a restriction |
| `starter_habit` | the class packs, seed data: class_code, title, activity type + threshold; `PRIMARY KEY (class_code, title)`. Only ever copied, never referenced |
| `habit` | one player's habit: id, user_id, title, activity type + threshold (the amount one tap logs), frequency (DAILY for v1), active, created_at. Copied from the class pack when the player picks starter habits after registering (decided 2026-11-27); the player adds their own and switches them on or off (decided 2026-11-24: per-player rows, no shared catalogue) |
| `habit_instance` | id, habit_id, user_id, period_start, status (OPEN / DONE / FAILED), completed_at; `UNIQUE (habit_id, period_start)` |
| `activity` | id, user_id, activity_type_code, amount (in the type's unit), client_request_id (uuid), habit_instance_id (null unless logged by a habit tap, day 3), created_at; `UNIQUE (user_id, client_request_id)` |
| `xp_event` | append-only ledger: id, user_id, stat, amount, source, activity_id, habit_instance_id, period_start, created_at; `UNIQUE (activity_id, stat)`; a partial unique index on `(user_id, source, period_start)` for period-based aura events; `CHECK (amount > 0 OR stat = 'AURA')`. `source` is a required code (`ACTIVITY`, `HABIT`, `PERFECT_DAY`, ...), not a free-text note |
| `guild`, `guild_member` | invite_code UNIQUE; one guild per user for v1 (`PRIMARY KEY (user_id)` on membership) |
| `raid` | id, guild_id, week_start, boss_name, max_hp, hp_remaining `CHECK (hp_remaining >= 0)`, status; `UNIQUE (guild_id, week_start)` |
| `raid_hit` | raid_id, activity_id, user_id, damage, killing_blow; `UNIQUE (raid_id, activity_id)` |

Levels and aura totals are derived from the ledger, never stored as a second source of truth.
The XP curve, the class packs and the aura numbers are game design: placeholder values, tuned
by playing.

### Aura rules -> placeholder, the owner's to tune

| Event | Aura | Written by |
| --- | --- | --- |
| Perfect day: every habit of the day checked off | + | daily close (story 3) |
| Streak milestone: 3, 7, 14, 30 days | + | daily close |
| Overkill: an activity at twice the habit's threshold or more | + | activity insert |
| Killing blow on the raid boss | + | raid hit (story 2) |
| Missed day: no habit checked off | - | daily close |

## API sketch

- `GET /api/classes` (public, for the register page), `POST /api/auth/register` now takes a
  `classCode`; form login with session cookie + CSRF (same-origin PWA, no JWT needed)
- `GET /api/me/starter-habits` -> the pack of the player's class; `POST /api/me/starter-habits`
  with `{"titles": [...]}` copies the chosen ones into the player's habits
- `GET /api/me/status` -> the status window: class, level per stat, XP to next level, aura,
  today's habits, streak, current raid
- `POST /api/habits/{instanceId}/complete` -> the one tap: the server logs an activity with the
  habit's threshold as the amount and derives the XP
- `POST /api/activities` (carries `clientRequestId`; a repeat returns the original),
  `GET /api/activities` -> for anything that is not a habit
- `GET /api/habits?period=today`
- `GET /api/me/habits`, `POST /api/me/habits` (title, activity type, threshold: a new habit
  in one form), `PATCH /api/me/habits/{id}` (switch a habit on or off)
- `POST /api/guilds`, `POST /api/guilds/join` (invite code), `GET /api/guilds/{id}/raid`,
  `GET /api/guilds/{id}/leaderboard` (aura ranking: the flex)
- `/actuator/health`, `/swagger-ui.html`

## Day plan

Day 1 is done. The pivot adds about half a day (chores below, classes, aura), paid for by
dropping penalty quests and weekly habits from v1. Dropping Strava frees day 4, which becomes
the buffer: catch-up first, then the cut list below in reverse.

### Pivot chores -> before day 2's feature work

- ✅ Rename in code (2026-11-14): package `io.github.vojtechjanku.overpowered`,
  `OverpoweredApplication`, `rootProject.name`, `spring.application.name`, page titles and
  headings, README, the database name in `.env.example`.
- ✅ Rename the GitHub repository to `Overpowered` (the owner, in Settings); GitHub redirects the old URL.
- V2 migration: the `AURA` stat, `player_class` with its rows, `app_user.class_code`.
- Register page and `RegistrationRequest`: pick a class.

| Day | Build | Done when |
| --- | --- | --- |
| 1 ✅ | Skeleton: Gradle project, compose with Postgres, Flyway V1 (users, stats, activity types), register + login, Dockerfile, CI | `docker compose up` serves a login page; CI green with one Testcontainers test |
| 2 ([steps](day-2.md)) | Pivot chores. Activities, XP ledger, levels, `GET /api/me/status`, server-side validation | unit tests on XP and level maths; integration test from activity to status |
| 3 ([steps](day-3.md)) | Habits: class starter packs copied into each player's `habit` rows, starter-habit pick after registering, generator (on adding habits and hourly; timezone, idempotent), one-tap completion, completion on activity insert, daily close with aura events, creating your own habit with a per-day cap, streak (gaps-and-islands SQL) | Clock-based tests around midnight in two zones pass; a new user has quests right after picking starter habits |
| ~~4~~ | ~~Strava~~ dropped 2026-11-19. Buffer: finish whatever days 2 and 3 left open | days 2 and 3 are merged and green |
| 5 ([steps](day-5.md)) | Guild + raid: create/join, weekly raid, atomic damage, killing blow (+aura), weekly resolution job, aura leaderboard | concurrency test passes |
| 6 ([steps](day-6.md)) | Frontend: class pick, status window, habits with one-tap check-off, habit on/off, raid HP bar, leaderboard; a tone pass over all copy; installable PWA | the 60-second Playwright test passes, plus one more |
| 7 | Presentation: seed-data generator, `EXPLAIN ANALYZE` story, OpenAPI, README, screenshots | the definition of done below holds |

**If behind, cut in this order:** notifications, PWA install, creating your own habits
(keep on/off), overkill aura, streak milestones (keep perfect day and missed day). **Never cut:** the four stories' tests, the 60-second test,
compose, CI, README.

**Stretch, only after done:** difficulty tiers for XP (considered 2026-11-24: a seeded
`difficulty` table, XP = the tier's XP instead of `amount × xp_per_unit` for taps and manual
activities, a default tier for existing habits; the XP rule lives only in `ActivityService.log`,
so the switch is contained), weekly habits, one-time quests (see the glossary), a shareable flex card, titles earned from aura,
notifications to the guild (Discord or Telegram webhook -> whichever the friends use), GitHub
push -> INT, ShedLock, hosting.

## Definition of done

- `git clone`, `cp .env.example .env`, `docker compose up` -> app on localhost with a seeded
  demo user, no other steps
- a new player goes from the register page to a first checked-off habit in under 60 seconds, typing
  only a username and a password (Playwright)
- CI green, badge in the README
- tests cover the four stories
- README: what it is, how to run, an architecture diagram, the four stories with links to their
  tests, the `EXPLAIN ANALYZE` before and after, why JPA here and SQL there
- the owner can explain every design choice and every line in an interview

## Open decisions

Settled:

- Name: **Overpowered** (2026-11-14; was "The System", settled 2026-11-11); GitHub repo
  `Vojtech-Janku/Overpowered`, Java package `io.github.vojtechjanku.overpowered`
- **Who writes the code** (settled 2026-11-11): **Claude scaffolds, the owner extends.** Claude
  wrote the day-1 skeleton and walked through it. From day 2 the owner writes the core (XP
  ledger, habits, idempotent submission, raid) and Claude reviews, explains Spring idioms and points
  at the right tool, without writing the feature for them. The four stories must be the owner's
  own code.

Open:

- The classes `[?]`: how many, their names and taglines, and each one's starter pack of three to
  five daily habits. The activity types so far are run, capoeira, cello and study.
- Whether a player can change class later, and what happens to their habit list `[?]`
- Aura numbers, and whether total aura can drop below zero `[?]`
- Stat set beyond AURA, XP curve, activity-to-stat mapping `[?]` -> placeholders until played with
- The glossary and flavour text: habit titles, boss names, what a guild is called `[?]` -> the
  owner's own invention
- Notification channel `[?]` -> what the friends actually use
- Hosting `[?]` -> only needed if friends should use it beyond a local demo
