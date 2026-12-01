# Day 5 -> guilds, the weekly raid, the aura leaderboard

Goal: friends form a guild with an invite code, every activity they log hits the guild's boss of
the week, exactly one hit lands the killing blow and earns aura for it, and the leaderboard ranks
the guild by aura. This is story 2 (atomic raid damage) and the flex half of the pitch. The
overall plan is in [PLAN.md](PLAN.md).

**Story 2 is yours** (steps 7 and 8): the atomic hit, the killing blow and the concurrency test
are one of the four stories you must be able to defend line by line, so you write them and
Claude reviews. The other steps you may hand to Claude, as on day 3.

## The model in one paragraph

A guild is a group of players with an invite code; a player is in at most one guild. Each guild
has one raid per week: a boss with a fixed amount of HP, created the first time anyone needs it
that week. Every activity a member logs deals damage equal to the XP it paid. The damage comes
off the boss in **one SQL statement**, so concurrent hits never lose each other's damage, and
the one hit that takes the boss to 0 is the killing blow. A weekly job closes the raids of past
weeks that nobody finished. Aura stays derived from `xp_event`, so the leaderboard is one query.

| Table | What it is | Who writes it |
| --- | --- | --- |
| `guild` | id, name, invite code | the player who creates it |
| `guild_member` | which guild a player is in; `PRIMARY KEY (user_id)` | create and join, leave |
| `boss` | the boss pool: name, flavour line, HP per member | seeded in V5, never changed by the app |
| `raid` | one guild's boss for one week: HP left, status | created lazily, hit by activities, closed by the job |
| `raid_hit` | one activity's hit on one raid: damage, killing blow | the hit |

## Decide first

- [ ] **The bosses:** three to five names with one flavour line each, your own invention (CLAUDE.md:
  never names from Magicka, Solo Leveling or any other work). Placeholders are fine until the
  day-6 tone pass.
- [ ] **Boss HP:** fixed when the raid is created. Recommended: `hp_per_member × members` at that
  moment, so a bigger guild gets a bigger boss. A player who joins mid-week doesn't change it.
  The number decides whether a guild of three can win in a week; tune it by playing.
- [ ] **Damage per activity:** recommended: **the XP the activity paid**, summed over its stats
  (a 5 km run: 50 VIT + 25 STR = 75 damage). One rule for taps and manual activities, already
  capped by story 4. Aura is never damage.
- [ ] **Whose week:** a raid week needs one start for the whole guild, and members can live in
  different timezones. Recommended: **the ISO week in UTC** (Monday 00:00 UTC): one reset moment
  for everyone, and the README says so. The alternative is a guild timezone taken from its
  creator; fairer for a local group, one more column.
- [ ] **Aura numbers:** the killing blow (placeholder +20). Optional: aura for every member who
  hit a defeated boss. Recommended: not in v1.
- [ ] **Leaving a guild:** in v1 or not. Recommended: yes, it is one `DELETE` and makes "one guild
  per player" usable. Past hits and aura stay; they are the player's history.

## Steps

1. [x] **Merge day 3, branch for day 5.** PR `day3_habits` → `main`, CI green, merge, then branch
   `day5_guilds` off `main`. After the merge V4 is frozen: everything below goes in V5.
2. [x] **V5 migration** (details below): `guild`, `guild_member`, `boss` with the seed rows,
   `raid`, `raid_hit`, `KILLING_BLOW` in the `source` check, and the `xp_event` key widened
   to include `source`.
3. [x] **Entities and repositories** in a new package `guild`: `Guild`, `GuildMember` (JPA). The
   raid is read and written with `JdbcClient`, so it may stay without an entity.
4. [x] **Create, join, leave, show:** `POST /api/guilds` (name) → 201 with the invite code;
   `POST /api/guilds/join` (invite code); `POST /api/guilds/leave`; `GET /api/me/guild`. Already
   in a guild: 409. Unknown code: 404.
5. [x] **The raid of the week:** `RaidService.currentRaid(guildId)` creates this week's raid if
   it doesn't exist (`INSERT ... ON CONFLICT DO NOTHING`, the day-3 pattern) and returns it.
   `GET /api/guilds/{id}/raid`: a member sees boss, max HP, HP left, status and the hits;
   anyone else gets 404.
6. [ ] **Damage on every activity:** at the end of `ActivityService.log`, if the player is in a
   guild, call the raid hit with the activity's id and its XP total. A repeated
   `clientRequestId` returns before this point, so a retry never hits twice.
7. [ ] **Story 2, the atomic hit (yours):** one `UPDATE ... RETURNING` takes the damage off, the
   hit that reaches 0 is the killing blow: it sets the raid to `DEFEATED` and pays the aura.
   The `raid_hit` row is written in the same transaction.
8. [ ] **Story 2, the test (yours):** N players of one guild log an activity at the same moment
   from N threads; assert the final HP, exactly one killing blow, one aura event, N hits.
9. [ ] **Weekly resolution job:** raids of past weeks still `ACTIVE` become `ESCAPED`. The same
   job bean pattern as `DailyResetJob`, idempotent, so it may run hourly.
10. [ ] **Leaderboard:** `GET /api/guilds/{id}/leaderboard`: members ranked by total aura with
    `RANK()`, display name, class, aura. Members only.
11. [ ] **Status:** `GET /api/me/status` gets the current raid (boss, HP left, max HP), or
    `null` without a guild.
12. [ ] **Tests** for steps 4, 5, 6, 9, 10 and 11 (see "Tests worth having").
13. [ ] **Wrap up:** `./gradlew build`, CI green, update the `Status` line in `PLAN.md`.

## Done when

- two players form a guild with an invite code, and an activity of either shows up as damage on
  the guild's boss (test)
- the concurrency test passes: N simultaneous hits, the HP is exact, exactly one killing blow
- the leaderboard ranks the guild by aura (test)
- CI is green

## Not today

Any frontend beyond trying the endpoints (day 6: the raid HP bar and the leaderboard are there).
Several guilds per player, kicking members, guild roles, chat, notifications to the guild
(stretch), ShedLock for the jobs (stretch).

## Rules worth remembering

- **Read-modify-write loses updates.** `raid.setHp(raid.getHp() - damage); save(raid)` in two
  transactions at once: both read 500, both write 500 − their damage, one hit is lost. The fix
  is to let the database do the subtraction in one statement, where the row lock makes the
  second statement wait and then see the first one's result.
- **An `UPDATE` locks its row until the transaction ends**, not until the statement ends. The
  hit runs inside `log`'s transaction, so the raid row stays locked until the activity commits.
  That serialises a guild's hits, which is correct and fine at this size.
- **Lock in one order, or deadlock.** `log` locks the player's `app_user` row (the day cap) and
  then the raid row. Every path that takes both must take them in that order. Two transactions
  that lock A then B and B then A wait for each other forever; Postgres detects it and kills
  one with `deadlock detected`.
- **The week starts at** `LocalDate.now(clock.withZone(ZoneOffset.UTC)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))`
  (if you decide on the UTC week). Store it as a `date`, like `period_start`.
- **A concurrency test must not be `@Transactional`.** A test transaction is one connection;
  threads need their own. Each thread calls the service, each call is its own transaction, and
  the data the test set up must be committed first, or the threads can't see it.
- **Start the threads together:** a `CountDownLatch(1)` that every thread awaits, then one
  `countDown()`. Without it, the first thread is often done before the last one starts, and
  the test passes without ever racing.
- **The pool must be big enough.** Hikari's default is 10 connections; N threads plus the test
  need N + 1. Keep N at 8, or raise `spring.datasource.hikari.maximum-pool-size` for that test.
- **Members only, as 404.** A guild you're not in is not found, the same rule as habits:
  a 403 would confirm it exists.

## Step 2 in detail: V5

```sql
CREATE TABLE guild (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(64) NOT NULL,
    invite_code varchar(16) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL
);

CREATE TABLE guild_member (
    user_id bigint PRIMARY KEY REFERENCES app_user (id),
    guild_id bigint NOT NULL REFERENCES guild (id),
    joined_at timestamptz NOT NULL
);
```

- **`PRIMARY KEY (user_id)` is "one guild per player"** in the schema. Joining a second guild
  breaks the key; the service checks first for a nice 409, the key is the guarantee.
- **The invite code:** random, from `SecureRandom`, 8 characters from an alphabet without
  look-alikes (no `0/O`, `1/l/I`). `UNIQUE` catches the rare collision; generate again then.
  Not `Random`: its output can be predicted, and the code is the only thing protecting a guild.

```sql
CREATE TABLE boss (
    code varchar(32) PRIMARY KEY,
    name varchar(64) NOT NULL,
    tagline varchar(256),
    hp_per_member integer NOT NULL CHECK (hp_per_member > 0)
);
-- your bosses here

CREATE TABLE raid (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    guild_id bigint NOT NULL REFERENCES guild (id),
    week_start date NOT NULL,
    boss_code varchar(32) NOT NULL REFERENCES boss (code),
    max_hp integer NOT NULL CHECK (max_hp > 0),
    hp_remaining integer NOT NULL CHECK (hp_remaining >= 0),
    status varchar(16) NOT NULL CHECK (status IN ('ACTIVE', 'DEFEATED', 'ESCAPED')),
    UNIQUE (guild_id, week_start),
    CHECK (hp_remaining <= max_hp),
    CHECK ((status = 'DEFEATED') = (hp_remaining = 0))
);

CREATE TABLE raid_hit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    raid_id bigint NOT NULL REFERENCES raid (id),
    activity_id bigint NOT NULL REFERENCES activity (id),
    user_id bigint NOT NULL REFERENCES app_user (id),
    damage integer NOT NULL CHECK (damage > 0),
    killing_blow boolean NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (raid_id, activity_id)
);
CREATE UNIQUE INDEX raid_one_killing_blow ON raid_hit (raid_id) WHERE killing_blow;
```

- **`UNIQUE (guild_id, week_start)`**: one raid per guild per week, and what makes the lazy
  creation safe when two members open the app at once.
- **`CHECK ((status = 'DEFEATED') = (hp_remaining = 0))`**: defeated exactly when the HP is 0,
  the same trick as `completed_at` on `habit_instance`.
- **`raid_one_killing_blow`**: a partial unique index that allows one `killing_blow = true` row
  per raid. The atomic `UPDATE` already guarantees it; the index makes a bug impossible to
  save instead of easy to miss. Belt and braces, and an interview point.
- **Which boss:** pick one at creation, for example by `week_start` so every guild meets the
  same boss that week, or at random. Your call.

```sql
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL', 'KILLING_BLOW'));

ALTER TABLE xp_event DROP CONSTRAINT xp_event_activity_id_stat_key;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_activity_source_stat_key
    UNIQUE (activity_id, source, stat);
```

- **Why the key changes:** `UNIQUE (activity_id, stat)` allows one `AURA` row per activity. An
  activity that overkills a habit (day 3) **and** lands the killing blow would need two, so the
  second insert would break the key and the whole activity would fail with a 500. With `source`
  in the key, each kind of event is still once per activity, which is all the idempotency
  ever needed.
- The constraint name is Postgres's default for an inline `UNIQUE`: `<table>_<columns>_key`.
  Check it with `\d xp_event` in `psql` if the migration says it doesn't exist.

## Step 5 in detail: the raid of the week

```sql
INSERT INTO raid (guild_id, week_start, boss_code, max_hp, hp_remaining, status)
SELECT :guildId, :weekStart, :bossCode, b.hp_per_member * m.members, b.hp_per_member * m.members, 'ACTIVE'
FROM boss b, (SELECT COUNT(*) AS members FROM guild_member WHERE guild_id = :guildId) m
WHERE b.code = :bossCode
ON CONFLICT (guild_id, week_start) DO NOTHING
```

Then `SELECT` the raid by `(guild_id, week_start)`. Two members at the same moment: one insert
wins, the other does nothing, both read the same raid. No job has to create raids, and a guild
nobody uses this week has no raid row.

## Steps 6 and 7 in detail: the hit

### Where it is called (step 6)

At the end of `log`, after the XP events: the damage is the sum of the `xp` values the loop just
wrote. Look up the player's guild (`guild_member`); none, or damage 0, means no hit. Then
`raidService.hit(userId, guildId, activityId, damage, now)`. It runs in `log`'s transaction: if
the hit fails, the activity rolls back with it, and the client's retry starts clean.

### The hit (step 7, yours)

1. `currentRaid(guildId)` for this week's raid id (step 5).
2. The atomic update, the heart of story 2:
   ```sql
   UPDATE raid SET hp_remaining = GREATEST(hp_remaining - :damage, 0)
   WHERE id = :raidId AND hp_remaining > 0
   RETURNING hp_remaining
   ```
   - No row back: the boss was already at 0 (or escaped). No hit, no error.
   - `0` back: this hit took it from above 0 to 0. **That is the killing blow**, and only one
     statement can ever see that: `AND hp_remaining > 0` excludes every later one.
   - Anything else: an ordinary hit.
3. Write the `raid_hit` row: damage, `killing_blow`.
4. On the killing blow: set the raid's status to `DEFEATED` (or do it in the same `UPDATE` with
   a `CASE`, so the `CHECK` never sees HP 0 and `ACTIVE`; think about which one the `CHECK`
   allows), and save an `AURA` event with source `KILLING_BLOW` and the activity's id.

Questions to answer before writing it, the interview will ask them too:

- Why `GREATEST(..., 0)` and not just `hp_remaining - :damage`? (The `CHECK`, and what a hit
  of 100 on a boss with 30 HP left should do.)
- Why is `RETURNING hp_remaining` enough to know the killing blow, without the HP before?
- What happens to a second hit that arrives while the first transaction holds the row lock?
- Why does the raid's status filter belong in the `WHERE`, and would `status = 'ACTIVE'`
  instead of `hp_remaining > 0` be the same?

## Step 8 in detail: the concurrency test (yours)

The shape, the code is yours:

1. Set up, committed (no `@Transactional` on the test): a guild of N players, this week's raid
   with a known max HP. Make the numbers say something: for example N = 8, each hit 75 damage,
   max HP 500, so the boss dies on the 7th hit and the 8th finds it dead.
2. An `ExecutorService` with N threads; each waits on a `CountDownLatch(1)`, then calls
   `activityService.log(...)` for its own player (a 5 km run). Release the latch, wait for all
   futures, and rethrow any exception a thread hit, or a failing thread goes unnoticed.
3. Assert: `hp_remaining` is 0; exactly one `raid_hit` with `killing_blow`; exactly one
   `KILLING_BLOW` event; the number of hits is the number of threads that got there before the
   boss died (7 here), the rest dealt nothing.
4. A second test with HP high enough that nobody kills it: final HP = max − N × damage, exactly.
   That one proves no update was lost.
5. Run it a few times. A race test that passes once proves little; one that passes 20 times in
   a row with the latch in place is convincing.

Optional, and good for the README: the same test against a naive read-modify-write version
fails (lost updates). Keep it as a test that shows the problem, disabled or in a separate class,
or just describe it.

## Step 9 in detail: the weekly resolution

```sql
UPDATE raid SET status = 'ESCAPED'
WHERE status = 'ACTIVE' AND week_start < :thisWeek
```

One statement for all guilds, idempotent, so the job may run every hour like the daily one.
Defeated raids were closed by their killing blow; the job only closes what nobody finished. A
hit can't reach an escaped raid: step 5 always picks this week's raid.

## Step 10 in detail: the leaderboard

```sql
SELECT u.display_name, u.class_code, COALESCE(SUM(e.amount), 0) AS aura,
       RANK() OVER (ORDER BY COALESCE(SUM(e.amount), 0) DESC) AS rank
FROM guild_member gm
JOIN app_user u ON u.id = gm.user_id
LEFT JOIN xp_event e ON e.user_id = u.id AND e.stat = 'AURA'
WHERE gm.guild_id = :guildId
GROUP BY u.id, u.display_name, u.class_code
ORDER BY rank, u.display_name
```

- `LEFT JOIN` and `COALESCE`, so a member with no aura yet is on the board with 0.
- `RANK()` gives ties the same place and skips the next (1, 2, 2, 4); `DENSE_RANK()` doesn't skip
  (1, 2, 2, 3). Pick one and know why.
- Window functions run after `GROUP BY`, which is why `RANK()` can order by the `SUM`.
- Total aura, all time, including aura from before joining: it is the player's, not the
  guild's. A weekly board is a stretch idea.

## Tests worth having

- Create a guild: 201 with an invite code; the creator is a member. A second guild: 409.
- Join with the code: member; a wrong code: 404; already in a guild: 409. Leave: not a member,
  and the old hits and aura stay.
- The raid: created on first `GET`, the same raid on the second; max HP from the member count;
  a non-member gets 404.
- An activity of a member hits the raid with its XP as damage; a retried activity doesn't hit
  twice; a player without a guild logs normally; a tap hits too.
- A killing blow sets `DEFEATED` and pays aura once; a hit on a defeated boss deals nothing and
  the activity still succeeds.
- The overkill **and** killing blow from one activity both pay (the widened key).
- The weekly job: last week's `ACTIVE` raid becomes `ESCAPED`, this week's stays; running it
  twice changes nothing. Move the week by writing `week_start` with SQL, as the streak tests
  wrote past days, or use a clock you can move.
- The leaderboard: order by aura, ties share a rank, members without aura show 0, non-members
  get 404.
- The status shows the raid, and `null` without a guild.
