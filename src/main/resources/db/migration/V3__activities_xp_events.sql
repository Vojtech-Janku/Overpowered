-- V3 - activity, xp-event
--   activity for recording a real event that happened
--   xp-event for adding amount of xp to a chosen stat. activity can have multiple xp events

CREATE TABLE activity (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES app_user (id),
    activity_type_code varchar(16) NOT NULL REFERENCES activity_type (code),
    amount numeric NOT NULL CHECK (amount > 0),
    client_request_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (user_id, client_request_id)
);



CREATE TABLE xp_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES app_user (id),
    stat varchar(8) NOT NULL REFERENCES stat (code),
    amount integer NOT NULL,
    source varchar(32) NOT NULL CHECK (source IN ('ACTIVITY', 'HABIT', 'PERFECT_DAY')),
    activity_id bigint REFERENCES activity (id),
    created_at timestamptz NOT NULL,
    UNIQUE (activity_id, stat),
    CHECK (amount > 0 OR stat = 'AURA')
);



