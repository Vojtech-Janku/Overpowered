-- Questlines: a goal the player works toward, with the quests that get there under it. Open
-- until the player marks it finished; a finished one stays as a record, like a done quest.
CREATE TABLE questline (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES app_user (id),
    title       varchar(64) NOT NULL,
    status      varchar(8)  NOT NULL CHECK (status IN ('OPEN', 'FINISHED')),
    created_at  timestamptz NOT NULL,
    finished_at timestamptz,
    CHECK ((status = 'FINISHED') = (finished_at IS NOT NULL))
);
CREATE INDEX questline_user_status ON questline (user_id, status);

-- A quest may belong to one questline. Deleting the goal must not delete the work: its quests go
-- back to the loose list (SET NULL), done ones with what they paid.
ALTER TABLE quest ADD COLUMN questline_id bigint REFERENCES questline (id) ON DELETE SET NULL;
CREATE INDEX quest_questline ON quest (questline_id);

-- QUESTLINE: the Aura for the first questline finished in the player's day. period_start is that
-- day, so the unique period index (V4) lets one through per day.
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE'));
