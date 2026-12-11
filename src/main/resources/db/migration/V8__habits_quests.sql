-- Activities as the spec has them: a habit (repeated) or a quest (done once). Each is a title,
-- a difficulty and the stats it trains, so it can be created in one line. Typed amounts
-- (km, minutes, reps) and activity types go.

-- Habits and starter habits: difficulty and ticked stats replace the type and threshold.
ALTER TABLE habit ADD COLUMN difficulty varchar(8) NOT NULL DEFAULT 'EASY'
    CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD'));
ALTER TABLE starter_habit ADD COLUMN difficulty varchar(8) NOT NULL DEFAULT 'EASY'
    CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD'));

CREATE TABLE habit_stat (
    habit_id  bigint     NOT NULL REFERENCES habit (id) ON DELETE CASCADE,
    stat_code varchar(8) NOT NULL REFERENCES stat (code) CHECK (stat_code <> 'AURA'),
    PRIMARY KEY (habit_id, stat_code)
);

CREATE TABLE starter_habit_stat (
    class_code varchar(16) NOT NULL,
    title      varchar(64) NOT NULL,
    stat_code  varchar(8)  NOT NULL REFERENCES stat (code) CHECK (stat_code <> 'AURA'),
    PRIMARY KEY (class_code, title, stat_code),
    FOREIGN KEY (class_code, title) REFERENCES starter_habit (class_code, title) ON DELETE CASCADE
);

-- A habit keeps training what its activity type trained.
INSERT INTO habit_stat (habit_id, stat_code)
SELECT DISTINCT h.id, s.stat_code
FROM habit h JOIN activity_type_stat s ON s.activity_type_code = h.activity_type_code;

INSERT INTO starter_habit_stat (class_code, title, stat_code)
SELECT DISTINCT sh.class_code, sh.title, s.stat_code
FROM starter_habit sh JOIN activity_type_stat s ON s.activity_type_code = sh.activity_type_code;

ALTER TABLE habit         DROP COLUMN activity_type_code, DROP COLUMN threshold;
ALTER TABLE starter_habit DROP COLUMN activity_type_code, DROP COLUMN threshold;

-- Quests: done once. An open quest can be dropped; a finished one stays as a record.
CREATE TABLE quest (
    id           bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES app_user (id),
    title        varchar(64) NOT NULL,
    difficulty   varchar(8)  NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    status       varchar(8)  NOT NULL CHECK (status IN ('OPEN', 'DONE')),
    created_at   timestamptz NOT NULL,
    completed_at timestamptz,
    CHECK ((status = 'DONE') = (completed_at IS NOT NULL))
);
CREATE INDEX quest_user_status ON quest (user_id, status);

CREATE TABLE quest_stat (
    quest_id  bigint     NOT NULL REFERENCES quest (id) ON DELETE CASCADE,
    stat_code varchar(8) NOT NULL REFERENCES stat (code) CHECK (stat_code <> 'AURA'),
    PRIMARY KEY (quest_id, stat_code)
);

-- An activity is now the record of one thing done: a habit, a quest, today's mission or a
-- practice in the Monastery. Rows from before keep their XP and become kind LOG.
ALTER TABLE activity ADD COLUMN kind varchar(8);
ALTER TABLE activity ADD COLUMN title varchar(256);
ALTER TABLE activity ADD COLUMN difficulty varchar(8) CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD'));
ALTER TABLE activity ADD COLUMN quest_id bigint REFERENCES quest (id);
-- The player's local day the thing was done on: daily limits count by it.
ALTER TABLE activity ADD COLUMN day date;

UPDATE activity a SET
    kind  = CASE WHEN a.habit_instance_id IS NOT NULL THEN 'HABIT' ELSE 'LOG' END,
    title = t.name,
    day   = (a.created_at AT TIME ZONE u.timezone)::date
FROM activity_type t, app_user u
WHERE t.code = a.activity_type_code AND u.id = a.user_id;

ALTER TABLE activity ALTER COLUMN kind  SET NOT NULL;
ALTER TABLE activity ALTER COLUMN title SET NOT NULL;
ALTER TABLE activity ALTER COLUMN day   SET NOT NULL;
ALTER TABLE activity ADD CONSTRAINT activity_kind_check
    CHECK (kind IN ('LOG', 'HABIT', 'QUEST', 'MISSION', 'PRACTICE'));
-- What each kind points at. LOG rows are history only; new code never writes them.
ALTER TABLE activity ADD CONSTRAINT activity_kind_target_check CHECK (
    (kind = 'HABIT') = (habit_instance_id IS NOT NULL)
    AND (kind = 'QUEST') = (quest_id IS NOT NULL));

-- Each of these is done at most once; the database holds that even if two requests race.
CREATE UNIQUE INDEX activity_habit_instance_uq ON activity (habit_instance_id) WHERE habit_instance_id IS NOT NULL;
CREATE UNIQUE INDEX activity_quest_uq ON activity (quest_id) WHERE quest_id IS NOT NULL;
CREATE UNIQUE INDEX activity_mission_day_uq ON activity (user_id, day) WHERE kind = 'MISSION';
CREATE UNIQUE INDEX activity_practice_day_uq ON activity (user_id, day) WHERE kind = 'PRACTICE';
CREATE INDEX activity_user_kind_day ON activity (user_id, kind, day);

ALTER TABLE activity DROP COLUMN activity_type_code, DROP COLUMN amount;
DROP TABLE activity_type_stat;
DROP TABLE activity_type;
