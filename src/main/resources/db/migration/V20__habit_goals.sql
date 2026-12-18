-- A habit may have a goal instead of days: so many times a week or a month. Both columns are set
-- or both are null, and the times must fit the period (a week has 7 days, a month is capped at 28).
-- A goal habit has no habit_day rows.
ALTER TABLE habit ADD COLUMN goal_times smallint, ADD COLUMN goal_per varchar(5);
ALTER TABLE habit ADD CONSTRAINT habit_goal_check
    CHECK ((goal_times IS NULL) = (goal_per IS NULL)
           AND (goal_per IS NULL
                OR (goal_per = 'WEEK' AND goal_times BETWEEN 1 AND 7)
                OR (goal_per = 'MONTH' AND goal_times BETWEEN 1 AND 28)));

-- A goal habit's day nobody ticked is not a miss of that day, so the reset marks it SKIPPED, not
-- FAILED: only the period's total decides whether the goal was met.
ALTER TABLE habit_instance DROP CONSTRAINT habit_instance_status_check;
ALTER TABLE habit_instance ADD CONSTRAINT habit_instance_status_check
    CHECK (status IN ('OPEN', 'DONE', 'FAILED', 'SKIPPED'));

-- Whether a day's item was a goal habit's when it was made. A day keeps the mode it had: the reset
-- judges yesterday by this, so a habit switched between days and a goal next morning cannot
-- change how yesterday is judged. Every row so far is a habit on days.
ALTER TABLE habit_instance ADD COLUMN goal boolean NOT NULL DEFAULT false;

-- The goal met for one habit in one period. The primary key is "once per habit per period"; the
-- activity is the tick that reached the goal, so its reward can be shown again on a repeated tick.
CREATE TABLE habit_goal_met (
    habit_id     bigint      NOT NULL REFERENCES habit (id),
    per          varchar(5)  NOT NULL CHECK (per IN ('WEEK', 'MONTH')),
    period_start date        NOT NULL,
    activity_id  bigint      NOT NULL UNIQUE REFERENCES activity (id),
    PRIMARY KEY (habit_id, per, period_start)
);

-- HABIT_GOAL: the Aura for a met goal. The event names the tick's activity and carries no
-- period_start, so xp_event_period_uq cannot clash when two goal habits are met in one week.
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE',
                      'QUESTLINE_FAILED', 'HABIT_GOAL'));
