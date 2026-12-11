-- The spec's stats: Strength, Intelligence, Charisma, Dexterity and Tenacity (plus Aura).
-- Tenacity is constitution and willpower in one, so Vitality's history moves to it: what a
-- player has grown is never taken away.

INSERT INTO stat (code, name) VALUES ('TEN', 'Tenacity');

UPDATE xp_event           SET stat      = 'TEN' WHERE stat      = 'VIT';
UPDATE activity_type_stat SET stat_code = 'TEN' WHERE stat_code = 'VIT';
DELETE FROM stat WHERE code = 'VIT';

-- The order the spec lists them in, so every screen shows them the same way.
ALTER TABLE stat ADD COLUMN position smallint;
UPDATE stat SET position = CASE code
    WHEN 'STR' THEN 1 WHEN 'INT' THEN 2 WHEN 'CHA' THEN 3
    WHEN 'DEX' THEN 4 WHEN 'TEN' THEN 5 WHEN 'AURA' THEN 6 END;
ALTER TABLE stat ALTER COLUMN position SET NOT NULL;
ALTER TABLE stat ADD CONSTRAINT stat_position_key UNIQUE (position);
