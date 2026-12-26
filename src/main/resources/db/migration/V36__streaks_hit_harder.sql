-- What a habit's streak added to the hit, part of its damage. And whether the hit was magical (the
-- player's Intelligence was higher) or physical (Strength was); hits before this count as physical.
ALTER TABLE raid_hit ADD COLUMN streak_damage integer NOT NULL DEFAULT 0;
ALTER TABLE raid_hit ADD COLUMN magical boolean NOT NULL DEFAULT false;
ALTER TABLE raid_hit ADD CONSTRAINT raid_hit_streak_part CHECK (streak_damage BETWEEN 0 AND damage);
