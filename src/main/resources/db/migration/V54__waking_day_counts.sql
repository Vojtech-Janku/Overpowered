-- V54 - the day a player wakes by hand is an ordinary day: until_day is the last day in stone also
-- for them, the day before woken_on. The days that were safe under the rule before stay safe: for
-- who has woken already, the last day in stone is the day they woke.
--
-- petrification_check is V46's check on until_day, petrification_check1 the one on woken_on.

ALTER TABLE petrification DROP CONSTRAINT petrification_check1;
UPDATE petrification SET until_day = woken_on WHERE woken_on IS NOT NULL;
ALTER TABLE petrification ADD CONSTRAINT petrification_woken_on_check
    CHECK (woken_on > from_day AND woken_on <= until_day + 1);
