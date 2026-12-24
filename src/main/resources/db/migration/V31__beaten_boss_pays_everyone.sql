-- A beaten boss pays every guildmate who landed a hit on it, the same Aura each, not only the one
-- with the killing blow. raid_id names the boss the Aura is for. The killer's row also keeps the
-- activity or the skill that landed the blow, so the reward of that completion can show it.
ALTER TABLE xp_event ADD COLUMN raid_id bigint REFERENCES raid (id);

ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE',
                      'QUESTLINE_FAILED', 'HABIT_GOAL', 'PRACTICE', 'WAGER', 'BOSS_DEFEATED'));
-- Exactly the BOSS_DEFEATED rows name a raid. KILLING_BLOW stays for the Aura paid before this.
ALTER TABLE xp_event ADD CONSTRAINT xp_event_raid_check
    CHECK ((source = 'BOSS_DEFEATED') = (raid_id IS NOT NULL));

ALTER TABLE xp_event DROP CONSTRAINT xp_event_cause_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_cause_check
    CHECK (activity_id IS NOT NULL OR period_start IS NOT NULL OR flex_id IS NOT NULL
           OR questline_id IS NOT NULL OR skill_use_id IS NOT NULL OR raid_id IS NOT NULL);

-- Once per player and boss.
CREATE UNIQUE INDEX xp_event_raid_uq ON xp_event (raid_id, user_id) WHERE raid_id IS NOT NULL;
