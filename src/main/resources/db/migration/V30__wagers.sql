-- Wagers: a player stakes gold on one of their own open quests and it stands before the whole
-- guild for a week. The first guildmate to finish it takes the stake and a little Aura on top of
-- what the quest pays. If nobody does, half the stake and the quest come back.

-- A quest given away as a wager. It stays WAGERED once won: the deed is the winner's, recorded in
-- their activity. One nobody finished is OPEN again.
ALTER TABLE quest DROP CONSTRAINT quest_status_check;
ALTER TABLE quest ADD CONSTRAINT quest_status_check CHECK (status IN ('OPEN', 'DONE', 'WAGERED'));

CREATE TABLE wager (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Null only once the quest came back and its player deleted it: the stake's record stays.
    quest_id   bigint      REFERENCES quest (id) ON DELETE SET NULL,
    -- The guild it was placed in: it stays there even if the player leaves.
    guild_id   bigint      NOT NULL REFERENCES guild (id),
    -- Who staked the gold.
    user_id    bigint      NOT NULL REFERENCES app_user (id),
    stake      integer     NOT NULL CHECK (stake > 0),
    status     varchar(8)  NOT NULL CHECK (status IN ('OPEN', 'WON', 'LAPSED')),
    winner_id  bigint      REFERENCES app_user (id),
    created_at timestamptz NOT NULL,
    ends_at    timestamptz NOT NULL,
    closed_at  timestamptz,
    CHECK ((status = 'OPEN') = (closed_at IS NULL)),
    CHECK ((status = 'WON') = (winner_id IS NOT NULL)),
    CHECK (winner_id <> user_id),
    CHECK (quest_id IS NOT NULL OR status = 'LAPSED')
);
CREATE INDEX wager_guild ON wager (guild_id, status);
CREATE INDEX wager_user ON wager (user_id, status);
-- A quest stands as one wager at a time, and one that was won can't be staked again.
CREATE UNIQUE INDEX wager_quest_uq ON wager (quest_id) WHERE status <> 'LAPSED';

-- The stake leaves the purse at once; it goes to the winner, or half of it back.
ALTER TABLE gold_event ADD COLUMN wager_id bigint REFERENCES wager (id);
ALTER TABLE gold_event DROP CONSTRAINT gold_event_source_check;
ALTER TABLE gold_event ADD CONSTRAINT gold_event_source_check
    CHECK (source IN ('ACTIVITY', 'PURCHASE', 'WAGER_STAKE', 'WAGER_WON', 'WAGER_BACK'));
ALTER TABLE gold_event ADD CONSTRAINT gold_event_wager_check CHECK (
    (source IN ('WAGER_STAKE', 'WAGER_WON', 'WAGER_BACK')) = (wager_id IS NOT NULL)
    AND (source = 'WAGER_STAKE') = (wager_id IS NOT NULL AND amount < 0));
-- One stake in and one payout out per wager, whoever it goes to.
CREATE UNIQUE INDEX gold_event_wager_uq ON gold_event (wager_id, (amount > 0)) WHERE wager_id IS NOT NULL;

-- WAGER: the winner's Aura. The event names the activity that won it.
ALTER TABLE xp_event DROP CONSTRAINT xp_event_source_check;
ALTER TABLE xp_event ADD CONSTRAINT xp_event_source_check
    CHECK (source IN ('ACTIVITY', 'PERFECT_DAY', 'MISSED_DAY', 'STREAK', 'OVERKILL',
                      'KILLING_BLOW', 'FLEX', 'KUDOS', 'MISSION', 'ATONEMENT', 'QUESTLINE',
                      'QUESTLINE_FAILED', 'HABIT_GOAL', 'PRACTICE', 'WAGER'));

-- When the player last looked at the wagers: anything newer gets a quiet dot, nothing louder.
ALTER TABLE app_user ADD COLUMN wagers_seen_at timestamptz;
