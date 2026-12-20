-- A goal habit counts every tap: each tap is an activity of its own on the same day's item, so
-- the one-activity-per-item index skips taps. A tap's request id is the client's tap id, so a
-- resent tap still finds the activity it made the first time.
ALTER TABLE activity ADD COLUMN goal_tap boolean NOT NULL DEFAULT false;
DROP INDEX activity_habit_instance_uq;
CREATE UNIQUE INDEX activity_habit_instance_uq ON activity (habit_instance_id)
    WHERE habit_instance_id IS NOT NULL AND NOT goal_tap;
-- The partial unique index above no longer covers taps; counting a habit's taps needs one that does.
CREATE INDEX activity_habit_instance ON activity (habit_instance_id) WHERE habit_instance_id IS NOT NULL;
