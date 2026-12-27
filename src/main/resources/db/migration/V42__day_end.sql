-- V42 - a player chooses when their day ends, and can change their time zone.

ALTER TABLE app_user
    -- The hour the day ends at, in the player's time zone. 0 is midnight.
    ADD COLUMN day_ends_at       smallint NOT NULL DEFAULT 0 CHECK (day_ends_at BETWEEN 0 AND 6),
    -- A change starts with the player's next day: the day it was made on, and the moment that day
    -- ends. NULL for a player who never changed anything.
    ADD COLUMN day_changed_on    date,
    ADD COLUMN day_changed_until timestamptz,
    ADD CONSTRAINT app_user_day_change CHECK ((day_changed_on IS NULL) = (day_changed_until IS NULL)),
    -- Day 1 of the game. Until now counted from created_at, which another time zone could move.
    ADD COLUMN first_day         date;
UPDATE app_user SET first_day = (created_at AT TIME ZONE timezone)::date;
ALTER TABLE app_user ALTER COLUMN first_day SET NOT NULL;

-- The player's day a questline was started on, for the same reason.
ALTER TABLE questline ADD COLUMN started_on date;
UPDATE questline q SET started_on = (q.created_at AT TIME ZONE u.timezone)::date
FROM app_user u WHERE u.id = q.user_id;
ALTER TABLE questline ALTER COLUMN started_on SET NOT NULL;
