-- The Bard's main stat is Charisma since V12, so the old line about creation no longer fits.
UPDATE player_class
SET tagline = 'Master of the perception and emotions. Only through knowing others can one come to understand and shape their own nature.'
WHERE code = 'BARD';
