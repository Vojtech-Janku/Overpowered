# Day 5 walkthrough -> guilds, the weekly raid, the leaderboard (steps 1 to 11)

Read this with the code open. Every "why" here is a question an interviewer could ask. This
covers the branch mix-up, the schema, the entities, the guild endpoints, invite codes, the lazy
weekly raid, damage on every activity, story 2's atomic hit, the weekly job, the leaderboard and
the raid in the status. Step 8 (story 2's concurrency test) and step 12 (the other tests) are
left for later; section 15 says what they should prove.

## 1. The branch mix-up: why day 3 was missing

`day5_guild_raid` was branched off the **local** `main`, which still pointed at the day-2 merge.
Day 3 was merged on GitHub, so only `origin/main` had it.

- **`git fetch` updates `origin/main`, never your local `main`.** `git pull` updates only the
  branch you are on. Pulling while on `day3_habits`, then switching to `main`, leaves `main`
  where it was.
- **The fix was a merge, not a rebase:** `git switch main && git pull`, then
  `git merge main` on the feature branch. The branch was already pushed, and a rebase rewrites
  its commits, which needs a force push. A merge adds one commit on top.
- **The safe habit:** `git switch main && git pull` right before `git switch -c <new-branch>`,
  or branch straight off the remote: `git switch -c day5 origin/main` after a fetch.
- **The local database after the merge:** it had applied V5 without V4. Flyway refuses a
  database whose history is missing a migration it can see, so `docker compose down -v`
  reset it. Testcontainers never has the problem: every run starts empty.

## 2. The model

| Table | What it is | Who writes it |
| --- | --- | --- |
| `guild` | name, invite code | the player who creates it |
| `guild_member` | which guild a player is in; `PRIMARY KEY (user_id)` | create, join, leave |
| `boss` | the boss pool: name, tagline, HP per member | seeded in V5.1, never changed by the app |
| `raid` | one guild's boss for one week: max HP, HP left, status | created lazily, hit by activities (step 6), closed by the job (step 9) |
| `raid_hit` | one activity's hit on one raid: damage, killing blow | the hit (step 7) |

Decisions taken so far (the "Decide first" list in `day-5.md`):

- **The raid week is the ISO week in UTC**, Monday 00:00 UTC, for every guild. One reset moment
  for everyone; a guild timezone would be fairer for a local group but costs a column and a rule
  for who sets it.
- **Boss HP is `hp_per_member × members` when the raid is created**, and stays fixed for the week.
- **The boss rotates by week**: every guild meets the same boss in the same week.
- **Leaving is in v1.** It is one `DELETE`, and it makes "one guild per player" livable.

## 3. V5 migration: `V5__guild_boss_raid.sql`

- **`guild_member` has `PRIMARY KEY (user_id)`.** That one line is "a player is in at most one
  guild", enforced by the database. The service checks first for a friendly 409, but the key is
  the guarantee: no bug and no race can save a second membership.
- **`guild.invite_code UNIQUE`**: the code is how you find a guild, so two guilds must never
  share one. It also catches a random collision (section 7).
- **`raid` has `UNIQUE (guild_id, week_start)`**: one raid per guild per week. It is also what
  makes lazy creation safe when two members open the app at once (section 9).
- **`CHECK (hp_remaining >= 0)` and `CHECK (hp_remaining <= max_hp)`**: the HP can't leave its
  range, whatever the code does. The hit in step 7 needs `GREATEST(..., 0)` because of the first
  one.
- **`CHECK ((status = 'DEFEATED') = (hp_remaining = 0))`**: defeated exactly when the HP is 0.
  Both sides are booleans, so the check says they are equal: the same trick as `completed_at` on
  `habit_instance` in V4. It means the killing blow must set the HP and the status in one
  statement, or in one transaction before the check runs (step 7 decides which).
- **`raid_hit` has `UNIQUE (raid_id, activity_id)`**: an activity hits a raid at most once, so a
  retried activity can never hit twice, even if the code forgot to check.
- **`raid_one_killing_blow`**, a partial unique index `ON raid_hit (raid_id) WHERE killing_blow`:
  at most one killing blow per raid. The atomic `UPDATE` in step 7 already guarantees it; the
  index makes a bug impossible to save instead of easy to miss.
- **The `xp_event` key widened from `(activity_id, stat)` to `(activity_id, source, stat)`.** One
  activity can now earn two aura events: an overkill (day 3) and a killing blow. With the old key
  the second insert would break it and roll back the whole activity as a 500. With `source` in
  the key, each kind of event is still once per activity, which is all idempotency needs.
- **`KILLING_BLOW` added to the `source` check**: changing a `CHECK` means dropping and adding
  it again, as in V4. The constraint names are Postgres's defaults (`<table>_<column>_check`,
  `<table>_<columns>_key`).

## 4. V5.1: the bosses

- **Why a new file instead of editing V5:** V5 was already pushed, and `-- your bosses here` had
  never been filled in. Flyway stores a checksum of every applied migration; a changed file
  makes every database that ran it refuse to start. `V5.1` sorts after `V5` and before a later
  `V6`, the same pattern as `V1.1`.
- **The HP numbers are game design.** Damage will be the XP an activity paid: a 5 km run is
  75, an hour of capoeira 120, a poem 15. A regular player earns very roughly 350 to 1,000 XP a
  week, so 500 to 1,000 HP per member means a guild that plays every day wins late in the week,
  and one that slacks lets the boss escape. Tune by playing.
- **The names and taglines are the owner's own**, as the plan requires.

## 5. Entities: `Guild`, `GuildMember`, and no `Raid`

- **`Guild` uses `GenerationType.IDENTITY`**, like every runtime-created row: the database
  hands out the id.
- **`GuildMember`'s id is the player's id**, assigned by us, not generated. That needs
  `Persistable`. With an assigned id, Spring Data's `save` can't tell new from existing, so it
  calls `merge`, which `SELECT`s first and then *updates* an existing row. A player who "joins"
  a second guild would silently move instead of hitting the primary key. `isNew()` returning
  `true` until `@PostLoad`/`@PostPersist` makes `save` call `persist`, a plain `INSERT`, and the
  duplicate fails as it should.
- **`existsById(userId)` is "is this player in a guild"**, because the id is the user id. No
  separate `findByUserId` needed.
- **The raid has no entity.** Every write to it is a single SQL statement (the lazy insert, the
  atomic hit, the weekly close), and the hit runs while other transactions change the same row.
  An entity would be a stale copy that invites read-modify-write, which is exactly the bug
  story 2 is about.

## 6. Guild endpoints: `GuildController`, `GuildService` (step 4)

| Endpoint | Success | Errors |
| --- | --- | --- |
| `POST /api/guilds` `{"name"}` | 201, the guild with its invite code | 400 blank name, 409 already in a guild |
| `POST /api/guilds/join` `{"inviteCode"}` | 200, the guild joined | 404 unknown code, 409 already in a guild |
| `POST /api/guilds/leave` | 204 | 404 not in a guild |
| `GET /api/me/guild` | 200, your guild | 404 not in a guild |

- **A request record, not a bare `String`.** `@RequestBody` binds the whole body to one
  parameter: `@RequestBody String name` would receive the raw JSON text `{"name": "..."}`. The
  record maps the JSON object, carries `@NotBlank @Size(max = 64)` for `@Valid` to check, and can
  grow a field later without changing the API's shape. (`@Valid` on a bare `@RequestParam` with
  no constraint does nothing.)
- **`@ResponseStatus`** sets the status of a successful response: 201 Created for `create`, 204
  No Content for `leave`. Without it every normal return is 200. When the status or headers
  depend on runtime values (a `Location` header), return a `ResponseEntity` instead.
- **`leave` takes no guild id.** The server already knows the player's guild: the membership
  row's key is their id. A parameter would only be something to validate.
- **`GuildResponse` is in its own file**, not inside the controller. The service builds it, and
  a service importing a type from a controller points the dependency the wrong way.
- **`create` is `@Transactional`**: the guild and the creator's membership are saved together or
  not at all. A guild without its creator would be unreachable.
- **Check, then rely on the key.** `requireNoGuild` gives the friendly 409. Two requests at the
  same moment can both pass it; the primary key stops the second. `addMember` uses
  `saveAndFlush` inside a `try`, so that violation becomes a 409 too, instead of a 500 at commit
  (section 8).
- **`orElseThrow` takes a `Supplier`**: `() -> new ResponseStatusException(...)`. The exception
  is built only if the `Optional` is empty. Passing `new ResponseStatusException(...)` directly
  doesn't compile, and would build it on every call if it did.
- **Leaving deletes only the membership.** The player's hits and aura are their history and
  stay. The last member leaving leaves an empty guild behind; nothing breaks, and the code still
  works for someone to rejoin.

## 7. Invite codes

- **`SecureRandom`, not `Random`.** `java.util.Random` is a linear congruential generator over 48
  bits of state, and every output gives most of that state away. Someone who creates a guild or
  two and reads their codes can recover the state by brute force and compute every code the
  server hands out next. `SecureRandom` seeds from operating-system entropy and runs a
  cryptographic algorithm; its output reveals nothing about what comes next. The rule: anything
  random that protects something (tokens, codes, session ids) comes from `SecureRandom`.
- **One instance in a `static final` field.** Creating one per call seeds a new generator every
  time. Sharing it is safe **because the Javadoc says so** (since Java 9). Thread safety is a
  documented promise, never something you infer: a generator has internal state that every call
  reads and updates, and unprotected that would be a race.
- **The alphabet has no look-alikes:** digits 2 to 9 and upper-case letters without `I` and `O`,
  32 symbols. Upper case only, so a friend typing from a screenshot can't get the case wrong.
  32⁸ ≈ 10¹² codes: guessing one is hopeless, and a collision is rare.
- **`StringBuilder`, not `+=` in a loop**: each `+=` creates a new `String`.
- **Collisions: check, then let the key decide.** `freeInviteCode` draws again if the code exists
  (up to 5 times). Two creators drawing the same unused code in the same instant would both pass
  the check, and `UNIQUE (invite_code)` would stop the second as a 500. Rare enough to accept.
  - **Why not catch the duplicate and retry?** In Postgres, a failed statement aborts the whole
    transaction: every later statement fails until rollback. A retry needs its own transaction
    per attempt, and a `@Transactional(propagation = REQUIRES_NEW)` method called on `this`
    skips Spring's proxy and gets no new transaction at all. More moving parts for a case that
    practically never happens.

## 8. JPA and JDBC details that came up

**`save` vs `saveAndFlush`.** `save` registers the entity in the persistence context; Hibernate
writes the SQL at the flush, which is at commit or before a query that needs the table.
`saveAndFlush` sends it now (still uncommitted). It matters when you want to *catch* a
constraint violation: with plain `save` in a `@Transactional` method, the `INSERT` and its
exception happen at commit, in Spring's proxy after your method returned, outside your `try`.

- An entity with an **`IDENTITY` id is inserted immediately** on `save` anyway, because Hibernate
  needs the generated id back. That is why `guilds.save(guild).getId()` works in `create`.
- **Without `@Transactional` on the service method**, each repository call is its own
  transaction and commits immediately, so `save` behaves like `saveAndFlush`. Adding the
  annotation changes the flush timing; know that when you add it.

**`Instant` with Hibernate, `OffsetDateTime` with `JdbcClient`.** The JDBC 4.2 spec maps
`timestamp with time zone` to `OffsetDateTime`; `Instant` isn't on the list, so the Postgres
driver can't be relied on to bind or read one. Hibernate has its own `Instant` mapping and
converts before it talks to the driver. So entities keep `Instant` (the natural type for a
moment), and `JdbcClient` code passes `clock.instant().atOffset(ZoneOffset.UTC)` and reads
`OffsetDateTime` (`RaidResponse.Hit.createdAt`). The offset chosen doesn't matter: a
`timestamptz` stores a moment, not an offset.

## 9. The raid of the week: `RaidService` (step 5)

**The week.** `weekStart(clock)` is
`LocalDate.now(clock.withZone(ZoneOffset.UTC)).with(TemporalAdjusters.previousOrSame(MONDAY))`,
stored as a `date` like `period_start`. It's `static` and takes the clock, so a test can check
the boundary with fixed clocks without Spring.

**Lazy creation in one statement.**

```sql
INSERT INTO raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
SELECT :guildId, :weekStart, b.code, b.hp_per_member * m.members, b.hp_per_member * m.members, 'ACTIVE'
FROM boss b, (SELECT COUNT(*) AS members FROM guild_member WHERE guild_id = :guildId) m
WHERE b.code = :bossCode
ON CONFLICT (guild_id, week_start) DO NOTHING
```

then a `SELECT` of the id by `(guild_id, week_start)`.

- **No job creates raids.** The first request of the week does, and a guild nobody uses has no
  row. `currentRaid` returns the id, which is what the hit in step 7 needs.
- **Two members at the same moment:** both inserts run, the unique key lets one win, the other
  does nothing, and both read the same row. The day-3 generator pattern again. Checking "does it
  exist?" in Java first would race, and the loser's duplicate-key error would abort its
  transaction.
- **`INSERT ... SELECT`** computes max HP from the member count inside the statement: no count
  read into Java and written back, so no stale number.
- **Max HP is fixed at creation.** A player who joins mid-week doesn't change it; tested.

**Members only, as 404.** `raidFor` checks `members.findById(userId)` against the guild id
before anything else, and before the raid is created, so a stranger can't even make a guild's
raid exist. 404, not 403: a 403 would confirm the guild exists, the same rule as habits.

**The view** is two queries: the raid joined to its boss, and the hits joined to `app_user` for
display names, ordered by `created_at, id` (the id breaks ties between hits in the same
microsecond). Records map snake_case columns to camelCase components, as `TodayHabit` does.

**Boss rotation (`pickBoss`).**

```java
long offset = Math.floorMod(ChronoUnit.WEEKS.between(BOSS_SEED_DATE, weekStart), bossCount);
SELECT code FROM boss ORDER BY code LIMIT 1 OFFSET :offset
```

- Weeks are numbered from a fixed Monday; modulo the number of bosses is the position in the
  list; `OFFSET` skips that many rows. Every guild computes the same boss for the same week.
- **`ORDER BY code` is essential.** Without it SQL promises no order, and "the second row" could
  be a different boss on every call.
- **The count comes from the database**, not a constant: a migration that adds a boss puts it
  in the rotation, and one that removes a boss can't push the offset past the last row.
- **Empty pool checked before `floorMod`**: `floorMod(x, 0)` throws `ArithmeticException`, which
  would hide the clear "boss pool is empty" message.
- **`floorMod`, not `%`**: Java's `%` keeps the sign, so a week before the seed date gives a
  negative offset, which Postgres rejects. `floorMod` always returns 0 to count − 1.
- **`BOSS_SEED_DATE` is a `LocalDate`.** A `LocalDateTime` compiled (both are `Temporal`) but
  `WEEKS.between` converts the second argument to the first one's type, and a `LocalDate` has no
  time to become a `LocalDateTime`: a `DateTimeException` at runtime on every raid creation.

## 10. Damage on every activity (step 6)

`ActivityService.log` adds up the XP it writes into `damage` and, as its last step, calls
`raids.hitForActivity(userId, activityId, damage, now)`.

- **Damage is the XP the activity paid**, summed over its stats: a 5 km run is 50 VIT + 25 STR =
  75. One rule for taps and manual activities, and already capped by story 4's limits. Aura is
  never damage: the overkill event isn't in the sum.
- **Same transaction.** `hitForActivity` is `@Transactional` with the default `REQUIRED`, so it
  joins `log`'s transaction. A failed hit rolls the activity back too, and the client's retry
  starts clean. The alternative, a hit that can fail on its own, would leave activities that
  never reached the boss.
- **A retry never hits twice.** A repeated `clientRequestId` returns at the top of `log`, before
  anything is written. `UNIQUE (raid_id, activity_id)` on `raid_hit` is the backstop.
- **`RaidService` looks up the guild, not `ActivityService`.** The activity package passes the
  facts (who, which activity, how much); whether that hits a raid is the guild package's
  business. No guild, or damage 0, means no hit. Damage 0 is possible (0.05 km rounds down to
  0 XP), and `raid_hit`'s `CHECK (damage > 0)` would reject it.

## 11. Story 2: the atomic hit (step 7)

```sql
UPDATE raid
SET hp_remaining = GREATEST(hp_remaining - :damage, 0),
    status = CASE WHEN hp_remaining - :damage > 0 THEN status ELSE 'DEFEATED' END
WHERE id = :raidId AND hp_remaining > 0
RETURNING hp_remaining
```

then, if a row came back, the `raid_hit` row, and on the killing blow the aura.

- **The database does the subtraction.** Read-modify-write in Java (`SELECT` the HP, subtract,
  `UPDATE`) loses hits: two transactions both read 500, both write 500 − 75, and one hit is gone.
  One `UPDATE` with the arithmetic inside can't lose anything.
- **Why that holds under concurrency:** an `UPDATE` locks its row until the transaction ends.
  A second hit on the same raid waits for the lock. When it gets it, Postgres re-reads the row
  as the first transaction committed it, and re-checks the `WHERE` against the new values. So
  every hit sees the HP the previous one left. (This is Postgres's behaviour at the default
  `READ COMMITTED` level.)
- **`GREATEST(..., 0)`**: a 75 hit on a boss with 30 HP left must leave 0, not −45; the
  `CHECK (hp_remaining >= 0)` would otherwise fail and turn the player's run into a 500.
  (`COALESCE` was the first try: it only replaces `NULL`, so it let the HP go negative.)
- **`AND hp_remaining > 0` is the heart of it.** Only a statement that finds the HP above 0 can
  change the row, so only one statement can ever take it from above 0 to 0. That one gets `0`
  back from `RETURNING`: **the killing blow**, with no need to know the HP before. Every later
  hit matches no row.
- **No row back is a normal case**, not an error: the boss is already dead. `.optional()` and an
  early return with `isEmpty()`: no hit row, no aura, and the activity still succeeds.
  (`.orElseThrow()` there would have turned a dead boss into a 500 and lost the run.)
- **The status changes in the same statement.** Postgres checks
  `CHECK ((status = 'DEFEATED') = (hp_remaining = 0))` at the end of every statement, and a
  `CHECK` can't be deferred to commit. A separate `UPDATE` for the status would leave HP 0 and
  `ACTIVE` in between, and fail. **Inside `SET`, column names mean the old values**: every
  right-hand side is computed from the row as it was, so the `CASE` tests
  `hp_remaining - :damage`, not `hp_remaining = 0`.
- **The killing blow's aura** (`payKillingBlow`, +20, placeholder) is an `xp_event` with source
  `KILLING_BLOW` and the activity's id. No `ON CONFLICT`, unlike the daily close: that one is
  rerun on purpose; a killing blow happens once per raid, so a duplicate would be a bug and
  should fail loudly. The widened key from V5 lets the same activity also pay an overkill.
- **`raid_one_killing_blow`** would reject a second killing-blow row if the logic ever broke.
- **Lock order.** `log` locks the player's `app_user` row first (the day cap), then the raid
  row. Every path that takes both must take them in that order, or two transactions can wait
  for each other forever (Postgres detects it and kills one with `deadlock detected`). The raid
  row stays locked until the activity commits, which serialises a guild's hits: correct, and
  fine at this size.
- **`damage` stores the full hit**, even when the boss had less HP left. A choice: it is what
  the player dealt. The other choice, the HP actually removed, would make "total damage per
  player" add up to the boss's max HP.
- **The raid is created by the hit if needed**: `hit` calls `currentRaid` first, so the first
  activity of the week works even if nobody opened the raid page.

## 12. The weekly job (step 9)

```sql
UPDATE raid SET status = 'ESCAPED' WHERE status = 'ACTIVE' AND week_start < :thisWeek
```

- **One statement for every guild**, not a loop: there is no per-guild work, so there is nothing
  for one guild to fail on alone.
- **Idempotent**, so `WeeklyRaidJob` runs every hour (at :05), although a week ends once. A
  second run finds nothing; a run missed during a restart is caught up an hour later; two
  servers running it at once do no harm.
- **A separate bean**, like `DailyResetJob`: `@Transactional` works through Spring's proxy, and
  only calls from another bean go through it.
- **A hit can't reach an escaped raid**: `currentRaid` always picks this week's.
- The job logs only when something escaped, so the log isn't one line an hour about nothing.

## 13. The leaderboard (step 10)

```sql
SELECT RANK() OVER (ORDER BY COALESCE(SUM(e.amount), 0) DESC) AS rank,
       u.display_name, u.class_code, COALESCE(SUM(e.amount), 0) AS aura
FROM guild_member gm
JOIN app_user u ON u.id = gm.user_id
LEFT JOIN xp_event e ON e.user_id = u.id AND e.stat = 'AURA'
WHERE gm.guild_id = :guildId
GROUP BY u.id, u.display_name, u.class_code
ORDER BY rank, u.display_name
```

- **`LEFT JOIN` and `COALESCE`**: a member with no aura yet is on the board with 0. An inner join
  would drop them. The aura condition sits in the `ON`, not the `WHERE`: in the `WHERE` it would
  throw away the members without a matching row and undo the `LEFT JOIN`.
- **Window functions run after `GROUP BY`**, which is why `RANK()` can order by the `SUM`.
- **`RANK()`**: ties share a place and the next is skipped (1, 2, 2, 4), as in sport.
  `DENSE_RANK()` gives 1, 2, 2, 3; `ROW_NUMBER()` (the streak query) never ties.
- **Ties are listed by name**, so the order is the same on every request.
- **Total aura, all time**, including aura from before joining: it is the player's, not the
  guild's. A weekly board would be a `created_at` range in the join; a stretch idea.
- **Aura is derived, never stored**: the board is one query over the ledger, so it can't drift
  from the events.
- **Members only, as 404**, the same rule as the raid.

## 14. The raid in the status (step 11)

`StatusResponse` got a `raid` field: guild id, raid id, boss name, max HP, HP left, status; `null`
without a guild.

- **A summary, not the full raid**: the status window needs an HP bar, not the list of hits. The
  ids let the client open the raid page.
- **Opening the status creates this week's raid** if nobody has yet, the same lazy rule as the
  raid page and the hit. Lazy creation from three places is safe because it is one idempotent
  statement.
- **`null`, not a missing field or a 404**: the status is always there; "no guild" is a normal
  state of it.
- The `progression` package now depends on `guild` (for `RaidService`), as `activity` does.
  Neither `guild` class depends back, so there is no cycle.

## 15. Tests

### `GuildIntegrationTest` (10)

Create makes the creator a member; a second guild is 409; a blank name is 400; join with the
code; an unknown code is 404; joining while in a guild (another or your own) is 409; leaving
removes the membership, keeps the guild for the others and allows a new guild; leaving without
a guild is 404; no guild is 404 on `/api/me/guild`; invite codes are 8 characters and differ.

### `RaidIntegrationTest` (6)

The first request creates the raid and the second gets the same one (and one row in the
table); max HP is HP per member × members, unchanged by a mid-week join; a player without a
guild, a member of another guild and an unknown guild id all get 404, and the stranger's request
creates no raid; the week boundary on both sides of Sunday/Monday midnight UTC.

### `RaidHitIntegrationTest` (9)

Step 6: a player without a guild logs normally; a member's activity is saved with its XP; an
activity worth 0 XP doesn't hit; a member's activity hits with its XP as damage (75 for 5 km);
every member's activity counts; the first activity of the week creates the raid; a retried
activity doesn't hit twice; a tap hits (45 for 3 km); a player who left no longer hits, and
their old hits stay.

### Not written yet (steps 8 and 12)

- **Story 2's concurrency test** (step 8): 8 players, 75 damage each, a boss at 500 HP, started
  together with a `CountDownLatch`. Assert HP 0, `DEFEATED`, 7 hits, exactly one killing blow and
  one `KILLING_BLOW` event. A second test with HP high enough to survive asserts
  `max − 8 × 75` exactly: the proof that no update was lost. No `@Transactional` on the test,
  `Future.get()` on every thread, `@RepeatedTest` to run it many times.
- The killing blow sets `DEFEATED` and pays aura once; a hit on a dead boss deals nothing and the
  activity still succeeds; an overkill and a killing blow from one activity both pay.
- The weekly job escapes last week's raid, leaves this week's, and changes nothing the second
  time (move `week_start` back with SQL).
- The leaderboard: order, shared ranks on ties, 0 for members without aura, 404 for non-members.
- The status shows the raid for a member and `null` without a guild.
- Invite codes match the alphabet; the boss rotation over three weeks with two bosses.

### How they are built

- **Through the API**, like the day-3 tests: register, log in with `formLogin`, keep the
  `MockHttpSession`. The raid test sets guilds up with SQL because it was written before
  `POST /api/guilds` existed.
- **`TEST_BOSS` with `ON CONFLICT DO NOTHING`** in `@BeforeEach`: the raid tests don't depend on
  which bosses a migration seeds. Max HP is asserted against whichever boss the raid got, read
  with SQL, so adding bosses never breaks the test.
- **The week test is a plain unit test** of the static `weekStart` with `Clock.fixed`.

## Still open

- **Step 8, story 2's concurrency test**, and **step 12**, the other tests (section 15). The plan
  lists the four stories' tests under "never cut".
- The boss HP and the killing-blow aura (+20) are first guesses.
- `raid_hit.damage` is the full hit, not the HP removed (section 11).
- `RaidIntegrationTest` could set guilds up through the API now.
- An empty guild stays after its last member leaves; a cleanup is a stretch idea.
- The invite-code collision between two creators in the same instant is a 500 (section 7).
- The membership check is written twice (`RaidService.raidFor`, `GuildService.leaderboard`); a
  shared helper would remove that.

## Questions to be able to answer

1. Why was day 3 missing from the new branch, and why fix it with a merge, not a rebase?
2. How does the schema enforce "one guild per player"? Why check in Java as well?
3. Why does `GuildMember` implement `Persistable`? What goes wrong without it?
4. Why is there no `Raid` entity?
5. Why was the `xp_event` unique key widened to include `source`?
6. What does `CHECK ((status = 'DEFEATED') = (hp_remaining = 0))` say, and what does it force on
   the killing-blow code?
7. Why a partial unique index on `raid_hit` when the `UPDATE` already guarantees one killing blow?
8. Why are the bosses in V5.1 and not in V5? When may you still edit V5.1?
9. Why does `create` take a request record instead of `@RequestBody String name`?
10. What does `@ResponseStatus` do, and when would you return a `ResponseEntity` instead?
11. Two players join at the same instant, or one player double-taps "join". What happens?
12. `save` or `saveAndFlush`: when does it matter?
13. Why `SecureRandom` for invite codes? Is one shared instance thread-safe, and how do you know?
14. How do you handle invite-code collisions, and why not catch the exception and retry?
15. Why `Instant` in entities but `OffsetDateTime` with `JdbcClient`?
16. How is the weekly raid created, and what happens when two members open the app at once?
17. Why is max HP computed inside the `INSERT` and not in Java?
18. Why 404 and not 403 for a guild you're not in?
19. Why is the raid week in UTC and not in the player's timezone?
20. Explain the boss rotation. Why `ORDER BY`, why `floorMod`, why count in the database?
21. Why must `orElseThrow` get a lambda?
22. How does an activity damage the boss, and what happens to the activity if the hit fails?
23. Why does the damage come off in SQL and not in Java? What exactly goes wrong in Java?
24. Why `GREATEST(..., 0)`?
25. How do you know which hit is the killing blow without reading the HP first?
26. A second hit arrives while the first one's transaction holds the row. What happens?
27. Why does the status change in the same `UPDATE` as the HP? What does `hp_remaining` mean
    inside `SET`?
28. Would `status = 'ACTIVE'` in the `WHERE` do the same as `hp_remaining > 0`?
29. Why no `ON CONFLICT` on the killing-blow aura, when the daily close has one?
30. What is the lock order in `log`, and why does it matter?
31. Why is the weekly job safe to run every hour?
32. Explain the leaderboard query. Why `LEFT JOIN`, why the condition in `ON`, why `RANK()`?
33. How would you test story 2, and why would a test without a latch prove nothing?

## Answers

Short enough to say out loud. Each one ends with what to point at in the code.

**1. Why was day 3 missing?**
I branched off my local `main`, which was behind. `git fetch` updates `origin/main` but never
the local branch, and my `git pull` ran on `day3_habits`. The fix was to pull `main` and merge
it into the feature branch. A rebase would rewrite commits I had already pushed and need a force
push; a merge just adds a commit. Now I pull `main` right before branching.
*Point at:* the merge commit `Merge branch 'main' into day5_guild_raid`.

**2. "One guild per player" in the schema?**
`guild_member` has `PRIMARY KEY (user_id)`: a second row for the same player is impossible,
whatever the code does. The Java check is only for a friendly 409 in the normal case. Two
requests at the same moment can both pass the check; the key stops the second, and
`saveAndFlush` in a `try` turns that into a 409 as well.
*Point at:* V5 `guild_member`, `GuildService.requireNoGuild` and `addMember`.

**3. Why `Persistable`?**
The id is assigned (it's the user id), so Spring Data's `save` can't tell a new row from an
existing one and calls `merge`. `merge` selects first and updates an existing row: a player in a
guild who joins another would silently switch guilds instead of breaking the key. `isNew()`
returns `true` until the entity is loaded or persisted, so `save` calls `persist`, a plain
`INSERT`, and the duplicate fails.
*Point at:* `GuildMember`, its Javadoc, `joiningWhileInAGuildIs409`.

**4. Why no `Raid` entity?**
Every write to a raid is one SQL statement, and the hit changes the row while other
transactions change it too. An entity is a copy loaded at one moment; using it invites
`setHp(getHp() - damage)`, the read-modify-write that loses concurrent updates. Plain SQL keeps
the arithmetic in the database.
*Point at:* `RaidService`'s class Javadoc, step 7 in `day-5.md`.

**5. Why widen the `xp_event` key?**
`UNIQUE (activity_id, stat)` allows one `AURA` row per activity. An activity that overkills a
habit and lands the killing blow needs two, so the second insert would fail and roll back the
whole activity. With `source` in the key each kind of event is still once per activity, which
is what idempotency needs.
*Point at:* the end of V5.

**6. The status check?**
Both sides are booleans, and the check says they're equal: the raid is `DEFEATED` exactly when
the HP is 0. So the killing blow can't leave the row at HP 0 and `ACTIVE`, or `DEFEATED` with HP
left. It has to set both together, in one `UPDATE` with a `CASE`, or the check must not run in
between.
*Point at:* V5 `raid`, step 7.

**7. Why the partial unique index?**
Belt and braces. The atomic `UPDATE` means only one statement can see the HP go from above 0 to
0, so there is only ever one killing blow. The index makes a future bug impossible to save
instead of easy to miss: a second `killing_blow = true` row for the raid fails.
*Point at:* `raid_one_killing_blow` in V5.

**8. Why V5.1?**
V5 was pushed without the boss rows, and a pushed migration is never edited: Flyway checksums
every applied migration and refuses to start if one changed. `V5.1` sorts right after `V5`. I
may edit V5.1 until it's pushed; after that, a change is a new migration, and my local database
needs `docker compose down -v` if the file changed after it ran.
*Point at:* `V5.1__bosses.sql`, `V1.1__units_activity_types.sql`.

**9. Why a request record?**
`@RequestBody` binds the whole body to one parameter, so a `String` gets the raw JSON text. The
record maps the JSON object, carries the validation annotations that `@Valid` checks before my
method runs, and can grow a field without changing the API's shape. Every other POST in the
project works the same way.
*Point at:* `GuildController.CreateGuildRequest`, `aBlankNameIs400`.

**10. `@ResponseStatus`?**
It sets the status of a successful response: 201 for `create`, 204 for `leave`; otherwise
Spring returns 200. It's fixed at compile time. If the status or a header depends on the result,
like a `Location` header with the new id, I'd return `ResponseEntity.created(uri).body(...)`.
*Point at:* `GuildController.create` and `leave`.

**11. Two joins at the same instant?**
Both can pass `existsById`. Both try to insert; the primary key on `guild_member` lets one win.
The other gets a `DataIntegrityViolationException` at the flush, inside the `try` in
`addMember`, and returns 409. The database is the guarantee, the Java check is the common-case
message.
*Point at:* `GuildService.addMember`.

**12. `save` vs `saveAndFlush`?**
`save` defers the `INSERT` to the flush, normally at commit; `saveAndFlush` sends it now. It
matters when I want to catch a constraint violation: with `save` the exception surfaces at
commit, after my method returned, outside my `try`, as a 500. An `IDENTITY` entity is inserted
on `save` anyway, because Hibernate needs the id; that's why `guilds.save(...).getId()` works.
*Point at:* `addMember`, `create`, `HabitService.create` from day 3.

**13. Why `SecureRandom`?**
`Random` is a linear congruential generator, and a few outputs reveal its state: someone who
sees their own codes can predict the next guilds' codes and join them. `SecureRandom` is
cryptographically strong, so its output says nothing about the next one. One shared instance is
safe because its Javadoc documents it as safe for concurrent use; I don't infer thread safety
from what a class does.
*Point at:* `GuildService.RANDOM`, `generateInviteCode`.

**14. Invite-code collisions?**
With 32⁸ codes they're rare. I check whether the code exists and draw again, up to five times;
the unique key still catches the near-impossible case of two creators drawing the same new code
at once, as a 500. Catching the exception and retrying would need a fresh transaction per try,
because Postgres aborts the transaction after a failed statement, and `REQUIRES_NEW` on a method
of the same bean is bypassed by self-invocation. Not worth it here.
*Point at:* `freeInviteCode`.

**15. `Instant` vs `OffsetDateTime`?**
Who converts. In an entity, Hibernate maps `Instant` to `timestamptz` itself. With `JdbcClient`,
the JDBC driver binds the value, and the JDBC spec maps `timestamptz` to `OffsetDateTime`, not
`Instant`. So entities use `Instant`, SQL code uses `OffsetDateTime` in UTC. The offset doesn't
change what's stored: a `timestamptz` is a moment.
*Point at:* `GuildMember.joinedAt`, `RaidResponse.Hit.createdAt`, `HabitService.addStarterHabits`.

**16. How is the raid created?**
Lazily, by the first request of the week: `INSERT ... SELECT ... ON CONFLICT (guild_id,
week_start) DO NOTHING`, then a `SELECT` of the row. Two members at once both insert; the unique
key lets one win and the other does nothing; both read the same raid. No scheduled job, and no
rows for guilds nobody uses.
*Point at:* `RaidService.currentRaid`, `theFirstRequestCreatesTheRaidAndTheSecondGetsTheSameOne`.

**17. Why compute max HP in the `INSERT`?**
One statement reads the member count and writes the raid, so the number can't be stale and
there's no round trip to Java. Fixing it at creation also means a mid-week join doesn't make the
boss tougher for everyone.
*Point at:* the `INSERT ... SELECT` in `currentRaid`, `maxHpIsHpPerMemberTimesTheMembersAtCreation`.

**18. Why 404 for a guild you're not in?**
A 403 says "this exists, but not for you", which leaks which guild ids exist. A 404 makes a
guild you're not in look like no guild at all. The check also runs before the raid is created,
so a stranger's request changes nothing.
*Point at:* `RaidService.raidFor`, `aPlayerWithoutAGuildGets404`.

**19. Why a UTC week?**
A raid belongs to the whole guild, and members can live in different timezones; the week needs
one start for everyone. UTC is one moment, needs no extra column and is easy to explain. A guild
timezone would be fairer for a local group, but needs a column and a rule for who sets it.
*Point at:* `RaidService.weekStart`, `theWeekStartsOnMondayAtMidnightUtc`.

**20. The boss rotation?**
Weeks counted from a fixed Monday, modulo the number of bosses, used as an `OFFSET` into the
bosses ordered by code: every guild meets the same boss each week. `ORDER BY` because SQL gives
no order otherwise. `floorMod` because `%` can go negative and Postgres rejects a negative
offset. The count comes from the table so a new boss joins the rotation without a code change,
and an empty table is checked first because `floorMod` by zero throws.
*Point at:* `RaidService.pickBoss`.

**21. Why a lambda in `orElseThrow`?**
It takes a `Supplier`, a recipe for the exception, so the exception is only built when the
`Optional` is empty. Building exceptions isn't free: each one captures a stack trace.
*Point at:* `GuildService.join`.

**22. How does an activity damage the boss?**
At the end of `log`, the XP it just wrote is summed into `damage`, and `RaidService` hits the
player's guild raid with it, in the same transaction. If the hit fails, the activity rolls back
with it and the client's retry starts clean. A retry of a saved activity returns at the top of
`log`, so it never hits twice; `UNIQUE (raid_id, activity_id)` is the backstop.
*Point at:* `ActivityService.log`, `RaidService.hitForActivity`, `aRetriedActivityDoesNotHitTwice`.

**23. Why subtract in SQL?**
In Java it's three steps: read the HP, subtract, write it back. Two hits at once both read 500,
both write 500 minus their damage, and one hit is lost: the lost update. One `UPDATE` with the
subtraction inside runs under the row lock, so each hit starts from the result of the previous one.
*Point at:* the `UPDATE` in `RaidService.hit`.

**24. Why `GREATEST`?**
A hit can be bigger than the HP left: 75 on a boss with 30. Plain subtraction would give −45,
which breaks `CHECK (hp_remaining >= 0)` and fails the whole activity. `GREATEST(..., 0)` stops
at 0, which also makes "0 back" mean "dead".
*Point at:* the `SET` in `hit`, the `raid` checks in V5.

**25. Which hit is the killing blow?**
The `WHERE hp_remaining > 0` lets only a statement that finds the boss alive change the row. The
one that takes it to 0 gets `0` from `RETURNING`; every later one matches no row and gets
nothing back. So `0` back means "I killed it", with no read before and no race between read and
write.
*Point at:* `hit`, `raid_one_killing_blow` as the backstop.

**26. A second hit while the first holds the row?**
It waits: the first `UPDATE` holds the row lock until its transaction commits. Then Postgres
re-reads the committed row and re-checks the `WHERE` against it. If the first hit killed the
boss, `hp_remaining > 0` is now false and the second matches nothing. If not, it subtracts from
the new HP. Nothing is lost and nothing is applied twice.
*Point at:* `hit`, "Rules worth remembering" in `day-5.md`.

**27. Why the status in the same `UPDATE`?**
The `CHECK` says `DEFEATED` exactly when HP is 0, and Postgres checks it after every statement;
it can't be deferred. Setting the HP first and the status in a second statement fails in
between. In a `SET`, every column on the right means the old value, so the `CASE` asks whether
the old HP minus the damage is still above 0.
*Point at:* the `CASE` in `hit`.

**28. `status = 'ACTIVE'` instead of `hp_remaining > 0`?**
Here they're equivalent. By the `CHECK`, a raid with HP above 0 is never `DEFEATED`, and an
`ESCAPED` raid belongs to a past week, which `currentRaid` never returns. I filter on
`hp_remaining > 0` because it states the exact condition the killing-blow logic depends on: only
a statement that finds HP above 0 may take it to 0. With `status = 'ACTIVE'`, the reasoning goes
through the `CHECK` first.
*Point at:* the `WHERE` in `hit`, the `raid` checks in V5.

**29. Why no `ON CONFLICT` on the killing-blow aura?**
`ON CONFLICT DO NOTHING` in the daily close exists because that job is rerun on purpose and
must skip what it already paid. A killing blow happens once per raid, guaranteed by the
`UPDATE`. A duplicate would mean a bug, and skipping it silently would hide the bug.
*Point at:* `payKillingBlow`, `HabitService.awardAura`.

**30. The lock order?**
`log` locks the player's `app_user` row for the day cap, then the raid row in the hit. If another
path took the raid first and then a player row, two transactions could each hold what the other
needs and wait forever; Postgres would kill one with `deadlock detected`. Same order everywhere
prevents that. Holding the raid lock until commit serialises one guild's hits, which is fine at
this size.
*Point at:* `checkDayCap`, `hit`.

**31. Why can the weekly job run every hour?**
It's one idempotent statement: it only changes `ACTIVE` raids of past weeks into `ESCAPED`, so a
second run finds none. Extra runs are cheap, a missed run is caught up, and two servers running
it at once end in the same state.
*Point at:* `RaidService.escapePastRaids`, `WeeklyRaidJob`.

**32. The leaderboard query?**
Start from the guild's members, join their users, and `LEFT JOIN` their aura events, so members
with none still appear; `COALESCE` turns their `NULL` sum into 0. The `stat = 'AURA'` condition is
in the `ON` because in the `WHERE` it would drop those members again. Group per player, then
`RANK()` over the sums: window functions run after `GROUP BY`. `RANK` gives ties the same place
and skips the next, like a sports table; ties are then ordered by name for a stable list.
*Point at:* `GuildService.leaderboard`.

**33. How would you test story 2?**
N players in one guild, a boss with known HP, N threads each logging an activity, all waiting on
a `CountDownLatch` and released together. Assert the exact final HP, exactly one killing blow
and one aura event, and that hits after the kill dealt nothing. Without the latch, the first
thread often finishes before the last one starts: no overlap, so the test passes without ever
racing. The test must not be `@Transactional` (threads need their own connections and committed
setup), and it should call `get()` on every `Future` so a crashed thread fails the test.
*Point at:* step 8 in `day-5.md` (not written yet).
