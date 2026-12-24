-- A dormant quest: one the player means to do, but not now. Off the lists, not doable, and not
-- counted among the open quests until the player wakes it. It is in no questline: those have a
-- deadline running.
ALTER TABLE quest DROP CONSTRAINT quest_status_check;
ALTER TABLE quest ADD CONSTRAINT quest_status_check CHECK (status IN ('OPEN', 'DONE', 'WAGERED', 'DORMANT'));
ALTER TABLE quest ADD CONSTRAINT quest_dormant_loose_check CHECK (status <> 'DORMANT' OR questline_id IS NULL);
