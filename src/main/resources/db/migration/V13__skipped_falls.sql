-- A fall the player chose not to reflect on. It wins no Aura back and its crack stays, but the
-- Monastery stops asking about it. One row per fall, like a reflection.
CREATE TABLE skipped_fall (
    user_id    bigint      NOT NULL REFERENCES app_user (id),
    fall_day   date        NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, fall_day)
);
