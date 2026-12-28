-- V46 - a player who takes a break can turn to stone: nothing can be done and nothing can be lost
-- from from_day through until_day, both included.

CREATE TABLE petrification (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES app_user (id),
    from_day   date        NOT NULL,
    until_day  date        NOT NULL CHECK (until_day >= from_day),
    -- What the player is coming back to, in their own words. They read it again on waking.
    words      text        NOT NULL CHECK (length(words) BETWEEN 1 AND 200),
    -- The day the player woke up by hand, before the stone ended by itself. That day is still safe.
    woken_on   date        CHECK (woken_on > from_day AND woken_on <= until_day),
    -- When the player had read their words again.
    seen_at    timestamptz,
    created_at timestamptz NOT NULL,
    UNIQUE (user_id, from_day)
);
