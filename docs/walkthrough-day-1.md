# Day 1 walkthrough -> what each piece does and why

Read this with the code open. Every "why" here is a question an interviewer could ask.

## 1. Build: `build.gradle.kts`

- **Toolchain 25**: Gradle compiles with JDK 25 even if it was launched with another JDK.
- **Spring Boot 4 starters are finer-grained than Boot 3.** `spring-boot-starter-web` is now
  `spring-boot-starter-webmvc`; Flyway is only auto-configured with `spring-boot-starter-flyway`;
  each feature has a matching `*-test` starter (`webmvc-test` brings `@AutoConfigureMockMvc`).
- `flyway-database-postgresql`: Flyway keeps each database's support in its own module.
- `developmentOnly(spring-boot-docker-compose)`: used by `bootRun`, never packaged in the jar.
- `jar { enabled = false }`: only the executable Boot jar is built, so the Dockerfile has one jar.

## 2. Schema: `V1__users_stats_activity_types.sql`

- **Flyway owns the schema, Hibernate validates.** `ddl-auto: validate` makes the app refuse to
  start if an entity and the table disagree, so mistakes show up at startup, not in production.
  The SQL is reviewable, and the history is in version control.
- `GENERATED ALWAYS AS IDENTITY`: the SQL-standard auto-increment (`serial` is the old
  Postgres-only way). The entity uses `GenerationType.IDENTITY` to match.
- `CHECK (username = lower(username))`: the database enforces the rule, so a bug in Java can't
  store "Ada" next to "ada".
- `timestamptz`, plus `hibernate.jdbc.time_zone: UTC`: instants are stored unambiguously.
- `activity_type_stat` is a join table (activity -> stats, XP per unit) instead of a column per
  stat: adding a stat is a row, not a schema change.
- Seed data (stats, activity types) lives in the migration because the app cannot run without it.
  Tuning values later means **a new migration**: an applied migration is never edited, because
  Flyway checksums it and would refuse to start.

## 3. Accounts: `user/`

- `AppUser`: the JPA entity. Protected no-arg constructor for Hibernate, no setters: the fields
  are set once, through the constructor.
- `RegistrationService.register`: lowercases the username, hashes the password with BCrypt,
  takes "now" from the injected `Clock`. The duplicate check is **the `UNIQUE` constraint**: insert,
  and translate `DataIntegrityViolationException` into a 409. A "does it exist?" query first
  would race: two requests could both see "no" and both insert. This is the same idea as story 1
  in the plan (idempotent ingestion).
- `ErrorResponseException` + `spring.mvc.problemdetails.enabled`: errors come back as RFC 9457
  `application/problem+json` (`{type, title, status, detail}`) with no hand-written handler.
- `RegistrationRequest` uses Bean Validation (`@NotBlank`, `@Pattern`, `@Size`); `@Valid` on the
  controller turns a violation into a 400 before the service runs.
- Timezones: only IANA region ids (`Europe/Prague`) are accepted, not offsets like `+01:00`,
  because an offset does not know about summer time and the user's "day" would drift.

## 4. Security: `config/SecurityConfig.java`

- **Session cookie, not JWT.** The pages and the API share an origin, so the browser's session
  cookie is the simplest secure option: Spring stores the login server-side, logout really logs
  out, and there is no token to keep in JavaScript storage. JWTs pay off for third-party or
  cross-origin clients, which this app doesn't have.
- **CSRF stays on**, because cookies are sent automatically. Static pages cannot have the token
  rendered in, so they fetch it from `GET /api/auth/csrf` and send it back as the `_csrf` form
  field (login, logout) or the `X-CSRF-TOKEN` header (JSON). The test
  `registerWithoutCsrfTokenIsForbidden` proves it is enforced.
- **Two kinds of "not logged in"**: a browser asking for HTML is redirected to `/login.html`; an
  `/api/**` call gets a 401. Spring picks by request path and `Accept` header.
- `AppUserDetailsService` + a `PasswordEncoder` bean: Spring Boot wires them into form login by
  itself; Spring does the password check.
- `AppUserPrincipal` carries the user's database id, so later controllers can write
  `@AuthenticationPrincipal AppUserPrincipal me` and query by `me.id()`. It implements
  `CredentialsContainer`, so Spring drops the password hash from the session after login.

## 5. Time: `config/TimeConfig.java`

One `Clock` bean. Nothing calls `Instant.now()` directly. On day 3 the daily-quest tests replace it
with `Clock.fixed(...)` at 23:59 and 00:01 in two timezones.

## 6. Tests: `AuthFlowIntegrationTest`

- `@SpringBootTest` starts the whole app; `@AutoConfigureMockMvc` sends HTTP requests to it
  without a real port.
- `TestcontainersConfiguration`: a `PostgreSQLContainer` bean with `@ServiceConnection`. Spring
  points the datasource at the container. Flyway runs, so the tests use the real schema on the
  real database, not H2.
- `formLogin(...)` and `csrf()` come from `spring-security-test`.

## 7. Docker: `Dockerfile`, `compose.yaml`

- **Multi-stage**: the JDK and Gradle stay in the build stage; the runtime image holds only a JRE
  and the app, which makes it smaller and leaves less to attack. It runs as a non-root user.
- **Layered jar** (`-Djarmode=tools ... extract --layers`): dependencies, loader and our classes are
  separate image layers, so a code change rebuilds and re-pushes only the small top layer.
- `--mount=type=cache` keeps the Gradle cache between builds without baking it into the image.
- compose: Postgres has a `pg_isready` healthcheck, and the app has `depends_on: condition:
  service_healthy`, so it doesn't start before the database accepts connections. The data lives in
  a named volume. Postgres 18 images keep data under `/var/lib/postgresql/18/...`, so the volume
  mounts the parent directory.
- `spring.docker.compose.start.arguments: db`: in `bootRun`, Spring starts only the `db` service
  (not a second copy of the app) and connects to it automatically.

## 8. CI: `.github/workflows/ci.yml`

On every push: JDK 25, `./gradlew build` (GitHub's Ubuntu runners have Docker, so Testcontainers
works), then `docker build` to prove the image builds.

## Questions to be able to answer

1. Why Flyway instead of `ddl-auto: update`?
2. Why is the duplicate-username check a database constraint and not a query?
3. Why session cookies and not JWT here? When would you switch?
4. What does CSRF protect against, and why does the API need it when it's JSON?
5. Why inject a `Clock`?
6. Why Testcontainers instead of H2?
7. What does each Dockerfile stage contain, and why are the layers split?

## Answers

Short enough to say out loud. Each one ends with what to point at in the code.

**1. Why Flyway instead of `ddl-auto: update`?**
`update` guesses the schema from the entities, and it can only add: it never renames or drops a
column, never moves data, and nobody reviews what it does. Every environment ends up with whatever
its history happened to produce. Flyway runs versioned SQL files that are reviewed like code, in
the same order on every database, and records each one with a checksum in
`flyway_schema_history`, so an edited migration is caught. Hibernate runs with `validate`, so the
app refuses to start if the entities and the schema disagree.
*Point at:* `db/migration/`, `ddl-auto: validate` in `application.yaml`.

**2. Why is the duplicate-username check a database constraint and not a query?**
"Check, then insert" is a race. Two registrations for the same name can both run the check,
both see nothing, and both insert. The `UNIQUE` constraint is checked atomically by the database
for every writer, so exactly one insert wins, and the service turns the other's
`DataIntegrityViolationException` into a 409. The class check is different: classes are fixed
data that nobody creates at runtime, so checking first is safe there.
*Point at:* `RegistrationService.register`, `takenUsernameIsAConflict`.

**3. Why session cookies and not JWT here? When would you switch?**
The pages and the API are served from the same origin to a browser, which is exactly what session
cookies are for. The session lives on the server, so logout really ends it and a user can be
locked out at once. The cookie is `HttpOnly`, so JavaScript, and therefore an XSS bug, can't read
it. A JWT can't be revoked before it expires without extra machinery (a deny list or short
lifetimes with refresh tokens). I'd switch for clients that cookies don't suit: a native mobile
app, third-party API clients, or several services that must verify a user without sharing a
session store. Running several app instances doesn't force JWT by itself, because sessions can
move to a shared store with Spring Session (JDBC or Redis).
*Point at:* `SecurityConfig`.

**4. What does CSRF protect against, and why does the API need it when it's JSON?**
CSRF is another website making your browser send a request to ours. The browser attaches our
session cookie automatically, so the request runs as you. The token is something that site can't
read, so it can't forge a valid request. For JSON there are two reasons to keep it. First, login
and logout are plain form posts, which are the classic target. Second, "a form can't send JSON" is
weaker than it sounds: a lenient endpoint may also accept `text/plain` or form bodies, and a CORS
mistake later would open the door. `SameSite` cookies cut the risk further, but the token is the
check the server enforces itself.
*Point at:* `auth.js` (`getCsrf`), `registerWithoutCsrfTokenIsForbidden`.

**5. Why inject a `Clock`?**
Anything that depends on "now" can't be tested reliably if it calls `Instant.now()`: the result
changes every run, and you can't test 23:59 in Prague without waiting for it. With one `Clock`
bean, production uses the system clock, and a test swaps in `Clock.fixed(...)` at exactly the
moment it needs, such as just before and after midnight in two timezones, or a summer-time change.
It's the key to story 3, the daily reset.
*Point at:* `TimeConfig`, `RegistrationService` (`clock.instant()`).

**6. Why Testcontainers instead of H2?**
H2 is a different database pretending to be Postgres. This project relies on things H2 doesn't
support or behaves differently on: `GENERATED ALWAYS AS IDENTITY`, `timestamptz`, `JSONB`,
partial indexes, `RETURNING`, `GREATEST`, and Postgres's locking during concurrent updates (story
2). Tests on H2 could pass while production fails, or the migrations would need an H2-friendly
version. Testcontainers runs the same Postgres 18 as production, and Flyway applies the real
migrations to it. The cost is that tests need Docker and start a few seconds slower; Spring
reuses one container for every test class, which keeps that small.
*Point at:* `TestcontainersConfiguration` (`@ServiceConnection`).

**7. What does each Dockerfile stage contain, and why are the layers split?**
The build stage is a full JDK image with the Gradle wrapper and the source. It builds the jar
and extracts it into layers. The runtime stage is a JRE only, with no compiler, Gradle or source.
That makes it smaller and leaves less for an attacker to use, and it runs as a non-root user. The
jar is split into four image layers (dependencies, the Spring Boot loader, snapshot dependencies,
our own classes), ordered from least to most often changed. Docker caches and ships layers
separately, so a code change rebuilds and re-uploads only the small top layer, not the libraries
underneath. The `--mount=type=cache` keeps Gradle's downloads between builds without baking them
into the image.
*Point at:* `Dockerfile`.
