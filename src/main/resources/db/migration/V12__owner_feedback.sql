-- The owner's first round of feedback on the rebuild.

-- The Bard's main stat is Charisma: new habits and quests of a Bard train it by default.
UPDATE player_class SET main_stat = 'CHA' WHERE code = 'BARD';

-- A reflection has two questions now: what happened together with what you take from it
-- (lesson), and a reminder of your goal. The old first answer moves into the lesson, so
-- nothing a player wrote is lost.
ALTER TABLE reflection ALTER COLUMN lesson TYPE varchar(1000);
UPDATE reflection SET lesson = what_happened || E'\n\n' || lesson;
ALTER TABLE reflection DROP COLUMN what_happened;
