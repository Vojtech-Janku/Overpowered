-- V4: everything around habits

CREATE TABLE habit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES app_user (id),
    title varchar(64) NOT NULL,
    description varchar(256),
    activity_type_code varchar(32) NOT NULL REFERENCES activity_type (code),
    threshold numeric NOT NULL CHECK (threshold > 0) DEFAULT 1,
    frequency varchar(8) NOT NULL CHECK (frequency in ('DAILY')) DEFAULT 'DAILY',
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL,
    UNIQUE (user_id, title)
);

CREATE TABLE starter_habit (
    class_code varchar(16) NOT NULL REFERENCES player_class (code),
    title varchar(64) NOT NULL,
    description varchar(256),
    activity_type_code varchar(32) NOT NULL REFERENCES activity_type (code),
    threshold numeric NOT NULL CHECK (threshold > 0) DEFAULT 1,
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

ALTER TABLE activity_type      ALTER COLUMN code               TYPE varchar(32);
ALTER TABLE activity_type_stat ALTER COLUMN activity_type_code TYPE varchar(32);
ALTER TABLE activity           ALTER COLUMN activity_type_code TYPE varchar(32);

ALTER TABLE activity_type DROP CONSTRAINT activity_type_unit_check;
ALTER TABLE activity_type ADD CONSTRAINT activity_type_unit_check
    CHECK (unit IN ('km', 'min', 'reps', 'times'));

INSERT INTO activity_type (code, name, unit) VALUES
    ('READ_FROM_A_BOOK', 'Read a few pages from a book', 'times'),
    ('EXPLAIN_HOW_AN_OBJECT_WORKS', 'Pick an object and explain how it works', 'times'),
    ('WRITE_A_POEM', 'Write a short poem', 'times'),
    ('DRAW_SOMETHING', 'Draw something with a pencil', 'times');

INSERT INTO activity_type_stat (activity_type_code, stat_code, xp_per_unit) VALUES
    ('READ_FROM_A_BOOK', 'INT', 5),
    ('EXPLAIN_HOW_AN_OBJECT_WORKS', 'INT', 5),
    ('WRITE_A_POEM', 'CHA', 5),
    ('WRITE_A_POEM', 'INT', 10),
    ('DRAW_SOMETHING', 'DEX', 10);


INSERT INTO starter_habit (class_code, title, description, activity_type_code, threshold) VALUES
    ('SORCERER', 'Read from a book', 'Read 1 page from a book of your choice', 'READ_FROM_A_BOOK', 1),
    ('SORCERER', 'Explain how an object works', 'Pick an object and explain how it works as well as you can. Try it without looking anything up.', 'EXPLAIN_HOW_AN_OBJECT_WORKS', 1),
    ('FIGHTER', 'Do 10 push-ups', NULL, 'PUSHUPS', 10),
    ('FIGHTER', 'Run 1 kilometer', NULL, 'RUN', 1),
    ('BARD', 'Write a poem', 'Write a short poem', 'WRITE_A_POEM', 1),
    ('BARD', 'Draw something', 'Draw something with a pencil', 'DRAW_SOMETHING', 1);

ALTER TABLE activity ADD COLUMN habit_instance_id bigint REFERENCES habit_instance (id);

ALTER TABLE xp_event ADD COLUMN period_start date;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_cause_check
    CHECK (activity_id IS NOT NULL OR period_start IS NOT NULL);
CREATE UNIQUE INDEX xp_event_period_uq ON xp_event (user_id, source, period_start)
    WHERE period_start IS NOT NULL;


ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL'));



ALTER TABLE player_class ADD COLUMN tagline varchar(256);

