-- The Aura Farm: the player's avatar lives here, and flexes earn Aura plus a little more for
-- each kudos from a guildmate.

-- Which placeholder silhouette the avatar uses, until a real avatar is generated.
ALTER TABLE app_user ADD COLUMN silhouette smallint NOT NULL DEFAULT 1
    CHECK (silhouette BETWEEN 1 AND 8);

-- A flex: a short status about something the player just did.
CREATE TABLE flex (
    id         bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint       NOT NULL REFERENCES app_user (id),
    text       varchar(140) NOT NULL CHECK (length(trim(text)) > 0),
    day        date         NOT NULL,
    created_at timestamptz  NOT NULL
);
CREATE INDEX flex_user_created ON flex (user_id, created_at DESC);

-- One kudos per person per flex; the primary key holds that even when two taps race.
CREATE TABLE kudos (
    flex_id    bigint      NOT NULL REFERENCES flex (id),
    giver_id   bigint      NOT NULL REFERENCES app_user (id),
    created_at timestamptz NOT NULL,
    PRIMARY KEY (flex_id, giver_id)
);

-- Aura from a flex or a kudos points at the flex; a kudos also at who gave it.
ALTER TABLE xp_event ADD COLUMN flex_id bigint REFERENCES flex (id);
ALTER TABLE xp_event ADD COLUMN from_user_id bigint REFERENCES app_user (id);

ALTER TABLE xp_event DROP CONSTRAINT xp_event_cause_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_cause_check
    CHECK (activity_id IS NOT NULL OR period_start IS NOT NULL OR flex_id IS NOT NULL);

-- New sources: FLEX and KUDOS here; MISSION (today's mission's Aura) and ATONEMENT (Aura won
-- back in the Monastery, once per fall: period_start is the day of the fall).
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT'));

CREATE UNIQUE INDEX xp_event_flex_uq  ON xp_event (flex_id) WHERE source = 'FLEX';
CREATE UNIQUE INDEX xp_event_kudos_uq ON xp_event (flex_id, from_user_id) WHERE source = 'KUDOS';
