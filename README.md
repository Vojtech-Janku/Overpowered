# Overpowered

currently running at <https://overpowered.you>, try it out!

[![CI](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml/badge.svg)](https://github.com/Vojtech-Janku/Overpowered/actions/workflows/ci.yml)

A real-life RPG habit tracker you can start using in under a minute. Register with a nickname,
an email and a password, pick a class, and today's habits are waiting. Habits and one-time quests earn XP
and gold, stats level up, style earns **Aura**, and a guild of friends fights a weekly raid boss
together.

**Stack:** Java 25, Spring Boot 4, PostgreSQL 18, Flyway, Docker, Testcontainers and Playwright,
with a plain-JavaScript frontend. Almost 500 automated tests run on every push.

<p>
  <img src="docs/screenshots/dungeon.png" width="69.5%" alt="The Dungeon: today's mission, habits, quests and the guild's boss of the week with the class skill under it">
  <img src="docs/screenshots/phone.png" width="28.5%" alt="The Dungeon on a phone, with the boss always in view at the bottom">
  <img src="docs/screenshots/aura-farm.png" width="49%" alt="The Aura Farm: the avatar with its aura, its gear and the stats">
  <img src="docs/screenshots/guild.png" width="49%" alt="The guild on the Aura Farm: everyone's avatars, the wagers and the flexes">
  <img src="docs/screenshots/agora.png" width="49%" alt="The Agora: the market, gear for the avatar, bought with gold">
  <img src="docs/screenshots/monastery.png" width="49%" alt="The Monastery: a reflection after a fall, or breathing and staring into a wall">
  <img src="docs/screenshots/register.png" width="49%" alt="Registration: a nickname, an email, a password and a class">
</p>

## Run it

Needs only Docker.

```bash
cp .env.example .env
docker compose up --build
```

Open <http://localhost:8080> and log in as **`demo`** with the password **`demo123`**: a player
with ten days of history, a guild, and today's habits left for you to check off. Or register
your own player.

To put it online for real players, see [deploy/README.md](deploy/README.md). It covers one small
server running Postgres, the app and Caddy for HTTPS, without the demo player, with a login that
lasts 30 days, and with nightly backups.

The Android app opens the live site in a window of its own: [android/README.md](android/README.md).

## What it does

- **Zero setup.** You type a nickname, an email and a password and pick a class. The class comes
  with starter habits, already ticked. The email can be confirmed later; from then on it works as
  a login too. Where the server can't send email, nobody is asked for one. With *Continue with
  Google* there is only the nickname and the class to pick.
- **One-tap habits.** One tap on its circle checks off a habit and pays its XP. You can add your
  own habits, pick the days of the week they are due or give them a goal instead (three times a
  week, twice a month, any days you like), drag them into your own order, edit them or switch
  them off, and each one keeps its own streak: in days, or in weeks or months for a goal. A goal
  habit is tapped once per session, as often as you like in a day, with a three-second pause
  between taps against a double tap.
- **Quests and today's mission.** A one-time quest is a title, a difficulty and the stats it
  trains. It pays XP and gold and damages the guild's boss. Quests are cards: the
  player drags them into an order, and in and out of a questline, a goal with a deadline that
  the player marks finished once its quests are done. A quest for some other day is dragged onto
  the moon: it lies dormant, out of sight until the player opens the dormant quests and wakes
  it. A habit dragged onto a questline lasts as long as it does: a repeating task with an end.
  After the deadline the app asks whether they made it; a fail, or no answer within a week,
  costs Aura. Everyone gets the same mission each day.
- **Levels and Aura.** Each stat levels up on a growing curve. Aura can't be logged: it is earned
  by style (a perfect day, a habit's goal met for the week or month, today's mission, a
  questline finished after its first day, a flex, kudos, a boss beaten together) and lost on a
  day with nothing checked off or on a failed questline.
- **An avatar with an aura.** A player picks one of their class's five silhouettes. The gear they
  wear shows on it, and the more Aura they have, the stronger the aura around it. They can change
  their class later and keep their Aura, gold, gear and levels.
- **Agora and Monastery.** From the third day, gold buys gear for the avatar in the Agora, the
  market. A fall costs a tenth of the player's Aura; a reflection in the Monastery wins half of
  that back, and skipping it wins nothing.
  Otherwise, the first breathing or wall-staring of the day there charges the class skill. For
  those who switch it on, a soft bell ends the three minutes at the wall.
- **Petrification.** For days away, a player turns to stone in a chamber of the Monastery, for up
  to two weeks. A statue can't do anything and can't lose anything: no falls, and streaks wait.
  The guild sees the avatar in stone and can read why.
- **Guilds and raids.** Friends join a guild with an invite code, see each other's avatars side by
  side and fight a weekly boss whose HP grows with the guild. A beaten boss lies defeated until the
  next one comes. Everyone who landed a hit on it earns Aura, and some bosses drop gear that gold
  can't buy.
- **Morale.** The Charisma of everyone in the guild who finished something yesterday makes all of
  the guild's hits land harder today, and more so the more of them there were.
- **Wagers.** A player drags a quest onto a coin and stakes gold on it, more for a harder quest.
  The first guildmate to finish it within a week takes the stake, the quest's pay and some Aura.
- **Class skills.** Each class has one skill against the boss, charged by the day's first
  exercise in the Monastery: the Fighter's Devastating Blow and the Sorcerer's Astral Bolt hit
  harder as their stat levels up, and the Bard's Inspiring Shout makes every guildmate's hit land
  harder for a day.
- **Settings.** Players change their nickname, email and password there, connect or disconnect
  Google, and choose when their day ends and in which time zone. A forgotten password is reset with a link sent by email.
- **Back to the real world.** After every 20 active minutes in a day the page blurs and asks
  whether the player shouldn't be out there instead. The browser keeps the count; the server
  never learns it.

## The engineering

The domain is small on purpose. The interesting part is how the backend stays correct when
requests are retried, when players act at the same moment, and across time zones. Each point
below is proved by a test.

### 1. A retried request counts once

A phone on a bad connection retries, and a player double-taps. Every completion gets a request
key that the server derives from what was completed (`quest:42`, `mission:2026-12-11`), stored as a
UUID in `client_request_id`. A repeat finds the first completion and gets the same answer, the
reward rebuilt from the ledger rows, and XP and gold are paid once. It's the same idea as the
`Idempotency-Key` header in payment APIs.

Completing anything first locks the player's row (`SELECT ... FOR UPDATE`). Two identical requests
arriving together would otherwise both find nothing and both insert; now the second waits and
then finds the first one's activity. `UNIQUE (user_id, client_request_id)` is the backstop.

Code: [ActivityService]. Tests: [QuestFlowIntegrationTest] for a retry,
[ActivityRaceIntegrationTest] for eight identical requests at once.

### 2. Concurrent hits on one boss

Many guild members hit the same boss at once. Reading the HP, subtracting in Java and writing it
back would lose hits. One SQL statement doesn't (shortened here):

```sql
UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :damage, 0)
WHERE id = :raidId AND hp_remaining > 0
RETURNING hp_remaining
```

The row lock makes concurrent hits run one after another. Only the hit that takes the HP to 0
gets `0` back, so exactly one hit is the killing blow, and a partial unique index refuses a
second one.

Code: [RaidService]. Test: in [RaidConcurrencyIntegrationTest] eight players hit at once, no
damage is lost, and a boss that dies takes exactly one killing blow.

### 3. Midnight in every time zone

A player's day is their local day. It ends at midnight, or at another full hour from 10 p.m. to
4 a.m. if they choose so. A new hour or time zone starts with their next day, so it never brings
back a day that is over. A scheduled job creates each player's habits for their local date and
closes the day that ended: Aura for a perfect day, Aura lost for an empty one. Unique keys make a
second run harmless, so the job simply runs every 15 minutes. The time comes from an injected
`Clock`, which the tests replace with one they can move.

Code: [DailyResetJob], [HabitService], `today` in [AppUser]. Test: [PlayerDayTest] checks the day for
every kind of change; [DailyResetIntegrationTest] moves the clock past
midnight in Prague while it is still evening in New York, and runs the job twice.

### 4. The server decides every number

No endpoint grants XP or Aura. Clients tap a habit or complete a quest; the server works out the
XP and gold from its difficulty, and pays for at most 10 quests a day. The frontend never computes a
number: after every action it asks for the status again. Levels and totals are derived from an
append-only `xp_event` ledger and never stored a second time.

Code: [ActivityService], [StatusService], [LevelCurve]. Tests: the daily limit in
[QuestFlowIntegrationTest], the curve in [LevelCurveTest].

### 5. One index for the status window

The status window adds up a player's XP from the ledger every time it opens. To see how that
holds up, [perf/seed.sql] creates 2,000 players with 500 XP events each, a million rows. The
status query for one of them, measured with `EXPLAIN (ANALYZE, BUFFERS)`:

| | Before | After |
| --- | --- | --- |
| How it reads `xp_event` | `Parallel Seq Scan` | `Index Only Scan` |
| Rows read and thrown away | about 1,000,000 | 0 |
| 8 KB pages read, whole query | 10,316 | **10** |
| Execution time, on a laptop | 42 ms | **4.7 ms** |

No index started with `user_id` (Postgres doesn't index a foreign key by itself), so finding 500
rows meant reading the whole table. The fix is one index, in [migration V6]:

```sql
CREATE INDEX xp_event_user_stat ON xp_event (user_id, stat) INCLUDE (amount);
```

`user_id` comes first, so one player's events sit side by side. `stat` also serves the
queries that read only a player's `AURA` events, such as their Aura total. `INCLUDE (amount)`
puts everything the status query needs into the index, so Postgres never visits the table
(`Heap Fetches: 0`). The price is some disk space and one more index entry for every XP event
written.

### End to end

About 90 Playwright tests drive a real Chromium against the running app. Two of them tell the
story best. [SixtySecondsEndToEndTest] goes from the register page to a checked-off habit in under
60 seconds, typing only a nickname, an email and a password. [GuildRaidEndToEndTest] has two
players form a guild, and one player's habit shows up as damage on the other's screen.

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

| Piece | Choice |
| --- | --- |
| Schema | Flyway owns it, in versioned SQL migrations. Hibernate only validates (`ddl-auto: validate`) |
| Data access | JPA for ordinary CRUD. Plain SQL through `JdbcClient` where SQL is the point: the raid update, streaks (a CTE: the DONE days since the last missed one), idempotent inserts (`ON CONFLICT DO NOTHING`) |
| Login | Spring Security form login with a session cookie and CSRF tokens. Pages and API share one origin, so no JWT |
| Google login | Spring Security's OpenID Connect client. A player is known by Google's id of the account, not by its email. An email alone logs in only where Google runs the mailbox; everyone else connects the two in the settings |
| Email links | One-time links that confirm an address or reset a password. The link holds a random token and the database only its hash |
| Errors | RFC 9457 problem details. Uniqueness is enforced by database constraints, and a violation is reported as `409` |
| Frontend | HTML and JavaScript modules, no framework or build step. Player input is always inserted as text, never as HTML, so a name can't inject a script |
| Tests | Integration tests run against a real Postgres in Docker (Testcontainers), not an in-memory substitute |
| Delivery | Multi-stage `Dockerfile`: a JDK builds, a JRE runs, as a non-root user. Compose starts the app once Postgres is healthy. GitHub Actions runs every test and builds the image on every push |

## Develop

Needs JDK 25, Docker, and the `.env` file from above.

```bash
./gradlew bootRun       # starts Postgres from compose.yaml, then the app on :8080
./gradlew build         # compiles and runs every test, end-to-end tests included
./gradlew screenshots   # retakes the screenshots above
```

- The first build downloads the Chromium that the end-to-end tests drive.
- The demo players exist only under the `demo` Spring profile, which `compose.yaml` switches
  on. For `bootRun`, set `SPRING_PROFILES_ACTIVE=demo`.
- **Swagger UI** documents the API at <http://localhost:8080/swagger-ui.html>. The docs are
  public, the API is not: log in to the app first, then "Try it out" works for `GET` requests.
  Other requests also need a CSRF token, from `GET /api/auth/csrf`.

## Limits

- It installs as an app on a phone or desktop only from `localhost` or over HTTPS, and it needs
  the server: there is no offline mode.
- A player is in one guild at a time.

[ActivityService]: src/main/java/io/github/vojtechjanku/overpowered/activity/ActivityService.java
[RaidService]: src/main/java/io/github/vojtechjanku/overpowered/guild/RaidService.java
[DailyResetJob]: src/main/java/io/github/vojtechjanku/overpowered/habit/DailyResetJob.java
[AppUser]: src/main/java/io/github/vojtechjanku/overpowered/user/AppUser.java
[HabitService]: src/main/java/io/github/vojtechjanku/overpowered/habit/HabitService.java
[StatusService]: src/main/java/io/github/vojtechjanku/overpowered/progression/StatusService.java
[LevelCurve]: src/main/java/io/github/vojtechjanku/overpowered/progression/LevelCurve.java
[migration V6]: src/main/resources/db/migration/V6__xp_event_user_stat_index.sql
[perf/seed.sql]: perf/seed.sql
[QuestFlowIntegrationTest]: src/test/java/io/github/vojtechjanku/overpowered/quest/QuestFlowIntegrationTest.java
[ActivityRaceIntegrationTest]: src/test/java/io/github/vojtechjanku/overpowered/activity/ActivityRaceIntegrationTest.java
[RaidConcurrencyIntegrationTest]: src/test/java/io/github/vojtechjanku/overpowered/guild/RaidConcurrencyIntegrationTest.java
[PlayerDayTest]: src/test/java/io/github/vojtechjanku/overpowered/user/PlayerDayTest.java
[DailyResetIntegrationTest]: src/test/java/io/github/vojtechjanku/overpowered/habit/DailyResetIntegrationTest.java
[LevelCurveTest]: src/test/java/io/github/vojtechjanku/overpowered/progression/LevelCurveTest.java
[SixtySecondsEndToEndTest]: src/test/java/io/github/vojtechjanku/overpowered/e2e/SixtySecondsEndToEndTest.java
[GuildRaidEndToEndTest]: src/test/java/io/github/vojtechjanku/overpowered/e2e/GuildRaidEndToEndTest.java
