-- The bosses had far more HP than a guild can deal in a week: seven members met one with 4,900. Now
-- each takes 200 to 500 per member, and the tougher ones still take more. The fight of this week
-- shrinks with its boss, for the members it was made for, and keeps the damage dealt. If that would
-- have beaten it already, it stays at 1: the next hit is the killing blow, and pays like any other.
WITH changed AS (
    UPDATE boss b
    SET hp_per_member = n.hp
    FROM (VALUES ('SHAMBLER', 200),
                 ('PALE_WEAVE', 220),
                 ('ABANDONED_BODY', 230),
                 ('APPLAUSE', 230),
                 ('FLAGELLANT_SAINT', 240),
                 ('PROCESSION', 240),
                 ('LENDER_OF_DAYS', 260),
                 ('REFLECTIONS', 300),
                 ('CORRECTOR', 340),
                 ('SEALED_KNIGHT', 380),
                 ('OBSCOURGE', 420),
                 ('SLEEPING_DRAGON', 420),
                 ('PALE_MOTHER', 460),
                 ('TWEAKER', 500)) AS n (code, hp)
    WHERE b.code = n.code
    RETURNING b.code, old.hp_per_member AS hp_before, new.hp_per_member AS hp_now
)
UPDATE raid r
SET max_hp = r.max_hp * c.hp_now / c.hp_before,
    hp_remaining = GREATEST(r.max_hp * c.hp_now / c.hp_before - (r.max_hp - r.hp_remaining), 1)
FROM changed c
WHERE r.boss_code = c.code
  AND r.status = 'ACTIVE'
  AND r.week_start >= date_trunc('week', now() AT TIME ZONE 'UTC')::date;
