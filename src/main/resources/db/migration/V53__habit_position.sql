-- The player orders their habits by dragging them: one order, for today's list and for the list of
-- all habits. Until now both went by the title, so that is the order everybody starts with. A
-- deleted habit's position means nothing.
ALTER TABLE habit ADD COLUMN position integer;
UPDATE habit h SET position = ranked.rn
FROM (SELECT id, row_number() OVER (PARTITION BY user_id ORDER BY title, id) AS rn FROM habit) ranked
WHERE ranked.id = h.id;
ALTER TABLE habit ALTER COLUMN position SET NOT NULL;
