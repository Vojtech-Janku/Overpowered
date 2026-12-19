-- The class skill is charged by the day's first exercise in the Monastery, no longer by Aura.
-- A paid practice writes one row; a use spends the newest. Practices from before this migration
-- have no row, so every player starts with an empty charge.
CREATE TABLE skill_charge (
    activity_id bigint      PRIMARY KEY REFERENCES activity (id),
    user_id     bigint      NOT NULL REFERENCES app_user (id),
    created_at  timestamptz NOT NULL
);
CREATE INDEX skill_charge_user ON skill_charge (user_id, created_at DESC, activity_id DESC);
ALTER TABLE skill_use ADD COLUMN charge_activity_id bigint REFERENCES skill_charge (activity_id);
-- A charge is spent once: the player lock stops a double use first; this is the database's guard.
CREATE UNIQUE INDEX skill_use_one_per_practice ON skill_use (charge_activity_id)
    WHERE charge_activity_id IS NOT NULL;
-- Uses from the Aura days keep aura_gained; new ones leave it empty.
ALTER TABLE skill_use ALTER COLUMN aura_gained DROP NOT NULL;
DROP INDEX skill_use_one_per_charge;
