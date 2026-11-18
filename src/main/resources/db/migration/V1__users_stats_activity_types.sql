-- V1: players, the stats they level up, and the activities that feed those stats.
-- Flyway owns the schema; Hibernate runs with ddl-auto=validate and never changes it.

CREATE TABLE app_user (
    id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Stored lowercased, so "Ada" and "ada" cannot both register.
    username      varchar(32)  NOT NULL UNIQUE CHECK (username = lower(username)),
    password_hash varchar(100) NOT NULL,
    display_name  varchar(64)  NOT NULL,
    -- IANA zone id (Europe/Prague). Defines the user's local day for quests and streaks.
    timezone      varchar(64)  NOT NULL,
    created_at    timestamptz  NOT NULL
);

CREATE TABLE stat (
    code varchar(8)  PRIMARY KEY,
    name varchar(32) NOT NULL
);

CREATE TABLE activity_type (
    code varchar(16) PRIMARY KEY,
    name varchar(64) NOT NULL,
    unit varchar(8)  NOT NULL CHECK (unit IN ('km', 'min', 'reps'))
);

-- Which stats an activity raises, and by how much XP per unit (per km or per minute).
CREATE TABLE activity_type_stat (
    activity_type_code varchar(16) NOT NULL REFERENCES activity_type (code),
    stat_code          varchar(8)  NOT NULL REFERENCES stat (code),
    xp_per_unit        integer     NOT NULL CHECK (xp_per_unit > 0),
    PRIMARY KEY (activity_type_code, stat_code)
);

-- Placeholder game design: tune by playing, in a later migration (never edit this one once applied).
INSERT INTO stat (code, name) VALUES
    ('STR', 'Strength'),
    ('DEX', 'Dexterity'),
    ('CON', 'Constitution'),
    ('INT', 'Intelligence'),
    ('CHA', 'Charisma');

INSERT INTO activity_type (code, name, unit) VALUES
    ('RUN',      'Run',      'km'),
    ('PUSHUPS', 'Push-ups', 'reps'),
    ('PLAY_INSTRUMENT',    'Play a musical instrument',    'min'),
    ('STUDY',    'Study',    'min');

INSERT INTO activity_type_stat (activity_type_code, stat_code, xp_per_unit) VALUES
    ('RUN',             'CON', 10),
    ('PUSHUPS',         'STR', 1),
    ('PLAY_INSTRUMENT', 'DEX', 1),
    ('STUDY',           'INT', 1);
