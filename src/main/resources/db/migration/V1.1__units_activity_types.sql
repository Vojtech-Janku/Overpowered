-- V1.1: revise V1's placeholder stats and activity types, and add a 'reps' unit.
--   Stats: AGI and ART are replaced by DEX and CHA; STR, VIT and INT stay.
--   Activity types: push-ups are added, counted in reps; capoeira and cello are remapped.
-- V1 is already on main, so it is never edited; this migration corrects it instead. It is
-- numbered 1.1 to run before V2 (1 < 1.1 < 2), which was possible only because V2 had not been
-- applied anywhere yet. Once a version is released, fixes go in the next whole number.

-- Delete children before parents: the capoeira and cello mappings point at AGI and ART, so the
-- foreign keys refuse to delete those stats while the mappings exist. RUN and STUDY keep theirs.
DELETE FROM activity_type_stat WHERE activity_type_code IN ('CAPOEIRA', 'CELLO');

DELETE FROM stat WHERE code IN ('AGI', 'ART');
INSERT INTO stat (code, name) VALUES
    ('DEX', 'Dexterity'),
    ('CHA', 'Charisma');

-- A CHECK cannot be altered, only dropped and added again. V1 declared it inline, so Postgres
-- named it <table>_<column>_check; the new one keeps that name. It must exist before the first
-- 'reps' row below is inserted.
ALTER TABLE activity_type DROP CONSTRAINT activity_type_unit_check;
ALTER TABLE activity_type ADD CONSTRAINT activity_type_unit_check
    CHECK (unit IN ('km', 'min', 'reps'));

INSERT INTO activity_type (code, name, unit) VALUES
    ('PUSHUPS', 'Push-ups', 'reps');

-- XP per unit: per minute for capoeira and cello, per rep for push-ups.
-- A new unit also needs its cap in ActivityService.CAPS.
INSERT INTO activity_type_stat (activity_type_code, stat_code, xp_per_unit) VALUES
    ('CELLO',    'DEX', 1),
    ('CAPOEIRA', 'VIT', 1),
    ('CAPOEIRA', 'STR', 1),
    ('PUSHUPS',  'STR', 1);
