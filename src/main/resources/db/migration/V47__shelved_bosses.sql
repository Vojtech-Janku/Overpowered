-- Bosses that don't come any more. Their rows stay, because past fights point at them: the owner
-- dropped the Obscourge, and isn't sure about the pale mother yet.
ALTER TABLE boss ADD COLUMN shelved boolean NOT NULL DEFAULT false;
UPDATE boss SET shelved = true WHERE code IN ('OBSCOURGE', 'PALE_MOTHER');
