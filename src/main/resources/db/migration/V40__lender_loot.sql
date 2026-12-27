-- The lender of days drops The Midnight Toll, his broken clock ring: a shield that floats behind the head instead of
-- hanging on the arm.
INSERT INTO item (slot, name, description, for_sale, boss_code, art)
VALUES ('SHIELD', 'The Midnight Toll', 'The cracked ring of a great clock. It floats behind the head like a halo.', false, 'LENDER_OF_DAYS', 'broken-clock-ring');

-- A guild that beat him before this runs, in the week the ring was made for (28 December) or later,
-- gets it too, as the Saint's robe was given out in V37.
INSERT INTO player_item (user_id, item_id, slot, bought_at, unseen)
SELECT m.user_id, i.id, i.slot, now(), true
FROM raid r
JOIN item i ON i.boss_code = r.boss_code
JOIN guild_member m ON m.guild_id = r.guild_id
WHERE r.boss_code = 'LENDER_OF_DAYS' AND r.status = 'DEFEATED' AND r.week_start >= DATE '2026-12-28'
  AND EXISTS (SELECT 1 FROM raid_hit h WHERE h.raid_id = r.id AND h.user_id = m.user_id)
ON CONFLICT DO NOTHING;
