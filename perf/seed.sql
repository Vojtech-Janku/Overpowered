-- A big ledger for measuring queries: 2,000 players x 500 XP events = 1,000,000 rows.
-- For a local database only. Run it once, after the app has started and Flyway has made the tables:
--
--   docker compose exec -T db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < perf/seed.sql
--
-- A second run fails on the UNIQUE username and changes nothing.

\set ON_ERROR_STOP on
\timing on

BEGIN;

-- The same "random" numbers every time, so the data is the same on every machine.
SELECT setseed(0.42);

-- Nobody can log in as these players: '!' is not a BCrypt hash, so no password matches it.
INSERT INTO app_user (username, password_hash, display_name, timezone, created_at, class_code)
SELECT 'perf_' || n, '!', 'Perf ' || n, 'Europe/Prague', now() - interval '1 year',
       (ARRAY['FIGHTER', 'SORCERER', 'BARD'])[n % 3 + 1]
FROM generate_series(1, 2000) n;

-- 500 activities each, spread over the last year. ORDER BY the time mixes the players' rows
-- together on disk, as in real use. Inserted player by player, each player's rows would lie side
-- by side, and that would flatter the measurements.
INSERT INTO activity (user_id, activity_type_code, amount, client_request_id, created_at)
SELECT user_id, 'RUN', 1, gen_random_uuid(), created_at
FROM (
    SELECT u.id AS user_id, now() - random() * interval '365 days' AS created_at
    FROM app_user u, generate_series(1, 500)
    WHERE u.username LIKE 'perf\_%'
) a
ORDER BY created_at;

-- One XP event per activity, dealt out evenly over the stats, AURA included (the leaderboard
-- needs it). An activity pays aura only as OVERKILL.
INSERT INTO xp_event (user_id, stat, amount, source, activity_id, created_at)
SELECT a.user_id, s.code, 10, CASE s.code WHEN 'AURA' THEN 'OVERKILL' ELSE 'ACTIVITY' END,
       a.id, a.created_at
FROM activity a
JOIN app_user u ON u.id = a.user_id
JOIN (
    SELECT code, ROW_NUMBER() OVER (ORDER BY code) - 1 AS n, COUNT(*) OVER () AS total
    FROM stat
) s ON s.n = a.id % s.total
WHERE u.username LIKE 'perf\_%'
ORDER BY a.created_at;

-- One guild of 50, for the leaderboard.
WITH g AS (
    INSERT INTO guild (name, invite_code, created_at)
    VALUES ('Perf guild', 'PERF', now())
    RETURNING id
)
INSERT INTO guild_member (user_id, guild_id, joined_at)
SELECT u.id, g.id, now()
FROM g, (SELECT id FROM app_user WHERE username LIKE 'perf\_%' ORDER BY id LIMIT 50) u;

COMMIT;

-- Refreshes the statistics the planner chooses from, and the visibility map that index-only
-- scans need. It cannot run inside a transaction.
VACUUM ANALYZE;

SELECT COUNT(*) AS xp_events, COUNT(DISTINCT user_id) AS players FROM xp_event;
