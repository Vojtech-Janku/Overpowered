-- The Agora keeps five items of each group; the rest are no longer sold. They stay in the table,
-- because players who bought one keep it, can wear it and see it in the Agora.
ALTER TABLE item ADD COLUMN for_sale boolean NOT NULL DEFAULT true;

UPDATE item SET for_sale = false
WHERE description NOT IN (
    -- Weapons
    'A greatsword that is one plate of dark iron, wider than the avatar.',
    'A broken sword: a hilt and a hand''s length of jagged blade. Later, a blade of light grows where the rest used to be.',
    'A staff with small stones orbiting its head.',
    'A scythe with a blade of clear ice.',
    'A lute with strings of light.',
    -- Shields
    'A black iron shield as tall as the avatar, with one narrow slit to look through.',
    'A round bronze shield polished like a mirror, with a sunburst.',
    'A tower shield with a horned skull fixed to its face.',
    'A small round shield with a long spike in the centre.',
    'A kite shield of white enamel with one black stripe.',
    -- Armour
    'Black plate armour with gold trim.',
    'Armour of black obsidian with glowing seams.',
    'Scale armour of overlapping silver leaves.',
    'Armour made from the ribs and skull of a great beast.',
    'A wolf pelt worn over chainmail.',
    -- Head
    'A helmet with two long curved horns.',
    'A helmet shaped like a beast''s skull.',
    'A smooth white mask with no face on it.',
    'A crown of black iron spikes.',
    'A silver circlet.',
    -- Clothes
    'A long crimson cloak with a fur collar.',
    'A cloak of black feathers.',
    'A torn black cloak that moves in a wind nobody else feels.',
    'A deep hood with only darkness where the face should be.',
    'Robes embroidered with silver stars that glimmer.',
    -- Gear
    'A lantern on a long pole.',
    'A belt of glowing potion bottles.',
    'A spellbook chained to the belt.',
    'A satchel full of scrolls.',
    'A drum at the hip.',
    -- Effects
    'Any weapon can burn, freeze or crackle with lightning.',
    'Eyes that glow.',
    'Glowing runes on the skin.',
    'Footprints that smoulder for a moment.',
    'Sparks or embers drifting around the avatar.'
);

-- A description with a typo above would quietly retire an item; stop the migration instead.
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM item WHERE for_sale) <> 35 THEN
        RAISE EXCEPTION 'V24 expected 35 items for sale, found %', (SELECT COUNT(*) FROM item WHERE for_sale);
    END IF;
END $$;
