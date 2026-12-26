-- Missed days in a row are one fall now. Before, each cost its own Aura: of every such stretch only
-- the last fall stays, which gives the Aura of the others back. A habit done in between ends a
-- stretch. What reflections won back stays.
DELETE FROM xp_event fall
WHERE fall.source = 'MISSED_DAY'
  AND EXISTS (SELECT 1 FROM xp_event later
              WHERE later.user_id = fall.user_id AND later.source = 'MISSED_DAY'
                AND later.period_start > fall.period_start
                AND NOT EXISTS (SELECT 1 FROM habit_instance up
                                WHERE up.user_id = fall.user_id AND up.status = 'DONE'
                                  AND up.period_start > fall.period_start
                                  AND up.period_start < later.period_start));
