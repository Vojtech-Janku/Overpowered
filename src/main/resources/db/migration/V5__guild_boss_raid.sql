--- V5 - guild, guild member, boss, raid

CREATE TABLE guild (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(64) NOT NULL,
    invite_code varchar(16) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL
);

CREATE TABLE guild_member (
    user_id bigint PRIMARY KEY REFERENCES app_user (id),
    guild_id bigint NOT NULL REFERENCES guild (id),
    joined_at timestamptz NOT NULL
);

CREATE TABLE boss (
    code varchar(32) PRIMARY KEY,
    name varchar(64) NOT NULL,
    tagline varchar(512),
    hp_per_member integer NOT NULL CHECK (hp_per_member > 0)
);

CREATE TABLE raid (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    guild_id bigint NOT NULL REFERENCES guild (id),
    week_start date NOT NULL,
    boss_code varchar(32) NOT NULL REFERENCES boss (code),
    max_hp integer NOT NULL CHECK (max_hp > 0),
    hp_remaining integer NOT NULL CHECK (hp_remaining >= 0),
    status varchar(16) NOT NULL CHECK (status IN ('ACTIVE', 'DEFEATED', 'ESCAPED')),
    UNIQUE (guild_id, week_start),
    CHECK (hp_remaining <= max_hp),
    CHECK ((status = 'DEFEATED') = (hp_remaining = 0))
);

CREATE TABLE raid_hit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    raid_id bigint NOT NULL REFERENCES raid (id),
    activity_id bigint NOT NULL REFERENCES activity (id),
    user_id bigint NOT NULL REFERENCES app_user (id),
    damage integer NOT NULL CHECK (damage > 0),
    killing_blow boolean NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (raid_id, activity_id)
);
CREATE UNIQUE INDEX raid_one_killing_blow ON raid_hit (raid_id) WHERE killing_blow;

ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL', 'KILLING_BLOW'));

ALTER TABLE xp_event DROP CONSTRAINT xp_event_activity_id_stat_key;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_activity_source_stat_key
    UNIQUE (activity_id, source, stat);