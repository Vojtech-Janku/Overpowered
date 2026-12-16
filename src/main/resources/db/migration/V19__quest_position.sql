-- Quests are cards the player drags into an order of their own, in a questline or on the loose
-- list. position is that order; it is only compared between quests of the same list. Existing
-- quests keep the order they were shown in: oldest first.
ALTER TABLE quest ADD COLUMN position integer;
UPDATE quest q SET position = ranked.rn
FROM (SELECT id, row_number() OVER (PARTITION BY user_id ORDER BY created_at, id) AS rn FROM quest) ranked
WHERE ranked.id = q.id;
ALTER TABLE quest ALTER COLUMN position SET NOT NULL;
