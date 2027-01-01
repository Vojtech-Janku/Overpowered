-- A goal habit counts every tap, as many in a day as the player makes, so a goal may ask for more
-- than one a day: up to 999 a week or a month.
ALTER TABLE habit DROP CONSTRAINT habit_goal_check;
ALTER TABLE habit ADD CONSTRAINT habit_goal_check
    CHECK ((goal_times IS NULL) = (goal_per IS NULL)
           AND (goal_per IS NULL OR (goal_per IN ('WEEK', 'MONTH') AND goal_times BETWEEN 1 AND 999)));
