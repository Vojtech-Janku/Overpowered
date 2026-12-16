-- The days of the week a habit is due, one row per day: the same shape as habit_stat, so the
-- entity reads both the same way. A habit that existed before this was due every day, and still is.
CREATE TABLE habit_day (
    habit_id bigint     NOT NULL REFERENCES habit (id) ON DELETE CASCADE,
    day      varchar(9) NOT NULL
        CHECK (day IN ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    PRIMARY KEY (habit_id, day)
);

INSERT INTO habit_day (habit_id, day)
SELECT h.id, d.day
FROM habit h
CROSS JOIN (VALUES ('MONDAY'), ('TUESDAY'), ('WEDNESDAY'), ('THURSDAY'), ('FRIDAY'), ('SATURDAY'),
                   ('SUNDAY')) AS d (day);
