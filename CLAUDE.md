# Overpowered (was "The System") -> notes for Claude sessions

- **Pivoted on 2026-11-14** to Overpowered: zero-setup RPG habit tracker with classes, an Aura stat
  and an over-the-top tone. The code is renamed (package `io.github.vojtechjanku.overpowered`);
  the GitHub repository is renamed to `Overpowered`; a local clone may still sit in a
  directory called `The-System`.
- The build plan is `docs/PLAN.md`. Read it at the start of every session and find the current day.
- The spec is one file, `SPEC.md`: the project on one page. The owner wants it short (decided
  2026-12-02, after a 49-file spec was scrapped as too granular). Add to it only what the owner
  asks for, a little at a time. Split a section into its own file only when it outgrows about
  one screen. The rules are at the bottom of `SPEC.md`.
- **The owner writes the core code from day 2 on** (decided 2026-11-11). It is a portfolio project
  they must defend line by line in interviews. Explain, review, point to the right Spring idiom,
  write small examples, and fix the build or tooling when asked, but do not write the feature for
  them unless they explicitly ask for that piece.
- Flavour text (class names, quest titles, boss names, the glossary) is the owner's own invention.
  Offer options only when asked, and never use names, art or text from Magicka, Solo Leveling or
  any other work.
- After each day, update the `Status` line in `docs/PLAN.md` and add a `docs/walkthrough-day-N.md`
  if the owner wants one.
- Stack: Java 25, Spring Boot 4.1 (Framework 7, Security 7, Hibernate 7), Gradle 9 Kotlin DSL,
  Flyway, PostgreSQL 18, Testcontainers 2. Boot 4 names: `spring-boot-starter-webmvc`,
  `spring-boot-starter-flyway`, `*-test` starters, `org.testcontainers.postgresql.PostgreSQLContainer`.
- Schema changes go in a new `V<n>__*.sql` migration. Never edit a migration that has been merged to
  `main`; one that exists only on a feature branch may still change.
- Run `./gradlew build` before every push; it needs a running Docker daemon for Testcontainers.
