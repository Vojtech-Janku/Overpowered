-- PRACTICE: the Aura of the day's first exercise in the Monastery, which no longer trains
-- Tenacity. The event names the practice's activity, like a mission's Aura.
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE',
                      'QUESTLINE_FAILED', 'HABIT_GOAL', 'PRACTICE'));
