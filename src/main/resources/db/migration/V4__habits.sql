-- V4: everything around habits

CREATE TABLE habit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES app_user (id),
    title varchar(64) NOT NULL,
    description varchar(256),
    activity_type_code varchar(16) NOT NULL REFERENCES activity_type (code),
    threshold numeric NOT NULL CHECK (threshold > 0),
    frequency varchar(8) NOT NULL CHECK (frequency in ('DAILY')) DEFAULT 'DAILY',
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL
);

CREATE TABLE starter_habit (
    class_code varchar(16) NOT NULL REFERENCES player_class (code),
    title varchar(64) NOT NULL,
    description varchar(256),
    activity_type_code varchar(16) NOT NULL REFERENCES activity_type (code),
    threshold numeric NOT NULL CHECK (threshold > 0),
    PRIMARY KEY (class_code, title)
);

CREATE TABLE habit_instance (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    habit_id bigint NOT NULL REFERENCES habit (id),
    user_id bigint NOT NULL REFERENCES app_user (id),
    period_start date NOT NULL,
    status varchar(8) NOT NULL CHECK (status IN ('OPEN', 'DONE', 'FAILED')),
    completed_at timestamptz,
    UNIQUE (habit_id, period_start),
    CHECK ((status = 'DONE') = (completed_at IS NOT NULL))
);

