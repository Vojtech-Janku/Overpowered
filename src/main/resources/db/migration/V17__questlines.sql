-- Questlines: a goal the player works toward, with the quests that get there under it, due by a
-- deadline (a day in the player's own time zone). Open until the player marks it finished, or
-- answers that they didn't make it; one left unanswered a week after its deadline fails on its
-- own. A closed one stays as a record, like a done quest.
CREATE TABLE questline (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES app_user (id),
    title      varchar(64) NOT NULL,
    deadline   date        NOT NULL,
    status     varchar(8)  NOT NULL CHECK (status IN ('OPEN', 'FINISHED', 'FAILED')),
    created_at timestamptz NOT NULL,
    closed_at  timestamptz,
    CHECK ((status = 'OPEN') = (closed_at IS NULL))
);
CREATE INDEX questline_user_status ON questline (user_id, status);

-- A quest may belong to one questline. Deleting the goal must not delete the work: its quests go
-- back to the loose list (SET NULL), done ones with what they paid.
ALTER TABLE quest ADD COLUMN questline_id bigint REFERENCES questline (id) ON DELETE SET NULL;
CREATE INDEX quest_questline ON quest (questline_id);

-- A closed questline's Aura: QUESTLINE for a finish, QUESTLINE_FAILED for a fail. The event names
-- its questline, and the unique index lets each questline pay or cost once.
ALTER TABLE xp_event ADD COLUMN questline_id bigint REFERENCES questline (id);
CREATE UNIQUE INDEX xp_event_questline_uq ON xp_event (questline_id) WHERE questline_id IS NOT NULL;

ALTER TABLE xp_event DROP CONSTRAINT xp_event_cause_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_cause_check
    CHECK (activity_id IS NOT NULL OR period_start IS NOT NULL OR flex_id IS NOT NULL
           OR questline_id IS NOT NULL);

ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE',
                      'QUESTLINE_FAILED'));
