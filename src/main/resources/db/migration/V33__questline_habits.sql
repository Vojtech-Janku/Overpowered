-- A habit in a questline lasts as long as the questline does: off the day's list once the deadline
-- has passed, switched off when the questline is finished or fails. Dropping the questline lets it go.
ALTER TABLE habit ADD COLUMN questline_id bigint REFERENCES questline (id) ON DELETE SET NULL;
CREATE INDEX habit_questline ON habit (questline_id) WHERE questline_id IS NOT NULL;
