-- A deleted habit leaves the player's lists but keeps its row: the days it was done, and the
-- activities that paid for them, point at it. It is never on a day again, and its title is free
-- for a new habit.
ALTER TABLE habit ADD COLUMN deleted_at timestamptz;
ALTER TABLE habit ADD CONSTRAINT habit_deleted_is_off CHECK (deleted_at IS NULL OR NOT active);

ALTER TABLE habit DROP CONSTRAINT habit_user_id_title_key;
CREATE UNIQUE INDEX habit_user_title_uq ON habit (user_id, title) WHERE deleted_at IS NULL;
