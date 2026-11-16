# Overpowered

A real-life RPG habit tracker with no setup: register, pick a class, and today's quests are
already waiting. Real activities (runs, practice, study) earn XP in stats, stats level up, style
earns Aura, and a guild of friends fights a weekly raid boss together. Built with **Java 25,
Spring Boot 4, PostgreSQL 18, Flyway and Docker**.

> Work in progress: day 1 of a one-week build ([plan](docs/PLAN.md)). Today: accounts, login and
> the schema for stats and activity types. Next: activities, the XP ledger and levels.

## Run it

Needs Docker only.

```bash
cp .env.example .env
docker compose up --build
```

Open <http://localhost:8080>, register, log in.

## Develop

Needs JDK 25 and Docker.

```bash
./gradlew bootRun   # starts Postgres from compose.yaml by itself, then the app on :8080
./gradlew build     # compiles and runs the tests against a throwaway Postgres (Testcontainers)
```

## How it is put together

| Piece | Where | Why |
| --- | --- | --- |
| Schema | `src/main/resources/db/migration` | Flyway owns the schema; Hibernate only validates it (`ddl-auto: validate`) |
| Login | `config/SecurityConfig.java` | Spring form login with a session cookie and CSRF, since the pages are served from the same origin, so no JWT |
| Accounts | `user/` | Usernames are unique in the database; registering a taken name is a 409 from the `UNIQUE` constraint, not from a racy "exists?" check |
| Time | `config/TimeConfig.java` | One `Clock` bean, so tests can fix "now" (needed for daily quests around midnight) |
| Frontend | `src/main/resources/static` | Plain HTML and JavaScript modules, no framework or build step |
| Tests | `src/test` | Integration tests against real Postgres in Docker via Testcontainers `@ServiceConnection` |
| Container | `Dockerfile`, `compose.yaml` | Multi-stage build (JDK builds, JRE runs, as a non-root user), layered jar, Postgres with a healthcheck the app waits for |
