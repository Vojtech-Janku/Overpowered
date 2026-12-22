-- Each item for sale names its drawing: its picture in the Agora (static/img/items/<art>.svg) and
-- the layer the avatar wears (src/main/resources/avatar). Both are drawn by tools/silhouettes.
-- The items the Agora no longer sells (V24) have no drawing; their owners see them by name.
ALTER TABLE item ADD COLUMN art varchar(32) UNIQUE;

UPDATE item SET art = drawing.art
FROM (VALUES
    ('A greatsword that is one plate of dark iron, wider than the avatar.', 'dark-iron-greatsword'),
    ('A broken sword: a hilt and a hand''s length of jagged blade. Later, a blade of light grows where the rest used to be.', 'broken-sword'),
    ('A staff with small stones orbiting its head.', 'orbiting-stones-staff'),
    ('A scythe with a blade of clear ice.', 'ice-scythe'),
    ('A lute with strings of light.', 'lute-of-light'),
    ('A black iron shield as tall as the avatar, with one narrow slit to look through.', 'slit-tower-shield'),
    ('A round bronze shield polished like a mirror, with a sunburst.', 'sunburst-shield'),
    ('A tower shield with a horned skull fixed to its face.', 'skull-tower-shield'),
    ('A small round shield with a long spike in the centre.', 'spiked-buckler'),
    ('A kite shield of white enamel with one black stripe.', 'white-kite-shield'),
    ('Black plate armour with gold trim.', 'gold-trim-plate'),
    ('Armour of black obsidian with glowing seams.', 'obsidian-armour'),
    ('Scale armour of overlapping silver leaves.', 'silver-scale-armour'),
    ('Armour made from the ribs and skull of a great beast.', 'beast-bone-armour'),
    ('A wolf pelt worn over chainmail.', 'wolf-pelt'),
    ('A helmet with two long curved horns.', 'horned-helmet'),
    ('A helmet shaped like a beast''s skull.', 'beast-skull-helmet'),
    ('A smooth white mask with no face on it.', 'faceless-mask'),
    ('A crown of black iron spikes.', 'iron-spike-crown'),
    ('A silver circlet.', 'silver-circlet'),
    ('A long crimson cloak with a fur collar.', 'crimson-cloak'),
    ('A cloak of black feathers.', 'feather-cloak'),
    ('A torn black cloak that moves in a wind nobody else feels.', 'torn-cloak'),
    ('A deep hood with only darkness where the face should be.', 'deep-hood'),
    ('Robes embroidered with silver stars that glimmer.', 'star-robes'),
    ('A lantern on a long pole.', 'lantern-pole'),
    ('A belt of glowing potion bottles.', 'potion-belt'),
    ('A spellbook chained to the belt.', 'chained-spellbook'),
    ('A satchel full of scrolls.', 'scroll-satchel'),
    ('A drum at the hip.', 'hip-drum'),
    ('Any weapon can burn, freeze or crackle with lightning.', 'element-weapon'),
    ('Eyes that glow.', 'glowing-eyes'),
    ('Glowing runes on the skin.', 'glowing-runes'),
    ('Footprints that smoulder for a moment.', 'smouldering-steps'),
    ('Sparks or embers drifting around the avatar.', 'drifting-sparks')
) AS drawing(description, art)
WHERE item.description = drawing.description;

-- A description with a typo above would leave an item undrawn; stop the migration instead.
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM item WHERE for_sale AND art IS NOT NULL) <> 35 THEN
        RAISE EXCEPTION 'V28 expected 35 items for sale with art, found %',
            (SELECT COUNT(*) FROM item WHERE for_sale AND art IS NOT NULL);
    END IF;
END $$;
