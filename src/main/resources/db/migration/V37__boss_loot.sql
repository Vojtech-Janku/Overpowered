-- Bosses drop gear the Agora doesn't sell. boss_code is the boss an item comes from; such an item is
-- never for sale and has no price. It has a name of its own; the Agora's items only have a description.
ALTER TABLE item ADD COLUMN boss_code varchar(32) REFERENCES boss (code);
ALTER TABLE item ADD COLUMN name varchar(64);
ALTER TABLE item ALTER COLUMN price DROP NOT NULL;
ALTER TABLE item ADD CONSTRAINT item_sold_or_dropped
    CHECK ((boss_code IS NULL) = (price IS NOT NULL) AND NOT (for_sale AND boss_code IS NOT NULL));

-- True for loot until the player has seen the card about it, or has put it on. For loot, bought_at is
-- when it dropped.
ALTER TABLE player_item ADD COLUMN unseen boolean NOT NULL DEFAULT false;

INSERT INTO item (slot, name, description, for_sale, boss_code, art)
VALUES ('CLOTHES', 'Vestments of the Saint', 'A torn black robe with gold trim and crimson stoles.', false, 'FLAGELLANT_SAINT', 'saint-robe');

-- A guild that beat the Saint before this runs, in the week the robe was made for (21 December) or
-- later, gets it too: whoever is still in the guild and landed a hit, as when a boss falls from now on.
INSERT INTO player_item (user_id, item_id, slot, bought_at, unseen)
SELECT m.user_id, i.id, i.slot, now(), true
FROM raid r
JOIN item i ON i.boss_code = r.boss_code
JOIN guild_member m ON m.guild_id = r.guild_id
WHERE r.status = 'DEFEATED' AND r.week_start >= DATE '2026-12-21'
  AND EXISTS (SELECT 1 FROM raid_hit h WHERE h.raid_id = r.id AND h.user_id = m.user_id)
ON CONFLICT DO NOTHING;
