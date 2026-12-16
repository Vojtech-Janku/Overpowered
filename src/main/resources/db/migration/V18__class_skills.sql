-- Class skills: one per class, acting on the guild's boss. The charge is not stored: it is the
-- Aura the player gained since their last use, read from xp_event. A use records aura_gained, the
-- player's total Aura gained at that moment, and the charge is the total now minus that one. A
-- total, not the newest xp_event id: Aura written by another player's request (a kudos) can take
-- an id before the use and appear after it, and it would fall below such a mark and never count.
CREATE TABLE skill_use (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         bigint      NOT NULL REFERENCES app_user (id),
    guild_id        bigint      NOT NULL REFERENCES guild (id),
    skill_code      varchar(20) NOT NULL
                    CHECK (skill_code IN ('DEVASTATING_BLOW', 'ASTRAL_BOLT', 'INSPIRING_SHOUT')),
    aura_gained     bigint      NOT NULL,
    created_at      timestamptz NOT NULL
);
CREATE INDEX skill_use_user ON skill_use (user_id, id);
-- A charge is spent once. A real second use needs new Aura, so a larger aura_gained; two uses
-- racing on one charge would record the same one. The player lock stops that first; this is the
-- database's own guard behind it.
CREATE UNIQUE INDEX skill_use_one_per_charge ON skill_use (user_id, aura_gained);
-- The guild's newest Inspiring Shout, read on every hit.
CREATE INDEX skill_use_shout ON skill_use (guild_id, created_at) WHERE skill_code = 'INSPIRING_SHOUT';

-- A hit on the boss comes from a finished activity or from a skill: exactly one of the two.
ALTER TABLE raid_hit ALTER COLUMN activity_id DROP NOT NULL;
ALTER TABLE raid_hit ADD COLUMN skill_use_id bigint REFERENCES skill_use (id);
ALTER TABLE raid_hit ADD CONSTRAINT raid_hit_one_cause CHECK (num_nonnulls(activity_id, skill_use_id) = 1);
CREATE UNIQUE INDEX raid_hit_skill_use_uq ON raid_hit (skill_use_id) WHERE skill_use_id IS NOT NULL;

-- A skill's killing blow pays Aura tied to the skill use, once.
ALTER TABLE xp_event ADD COLUMN skill_use_id bigint REFERENCES skill_use (id);
CREATE UNIQUE INDEX xp_event_skill_use_uq ON xp_event (skill_use_id, source) WHERE skill_use_id IS NOT NULL;

ALTER TABLE xp_event DROP CONSTRAINT xp_event_cause_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_cause_check
    CHECK (activity_id IS NOT NULL OR period_start IS NOT NULL OR flex_id IS NOT NULL
           OR questline_id IS NOT NULL OR skill_use_id IS NOT NULL);
