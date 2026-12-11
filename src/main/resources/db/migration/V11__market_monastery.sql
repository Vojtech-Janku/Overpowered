-- The Market sells gear for gold, and gold drops from everything the player really does.
-- The Monastery keeps the reflections written after a fall.

-- Gold is a ledger, like XP: the balance is the sum, so it can always be explained.
CREATE TABLE gold_event (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES app_user (id),
    amount      integer     NOT NULL CHECK (amount <> 0),
    source      varchar(16) NOT NULL CHECK (source IN ('ACTIVITY', 'PURCHASE')),
    activity_id bigint      REFERENCES activity (id),
    item_id     integer     REFERENCES item (id),
    created_at  timestamptz NOT NULL,
    CHECK ((source = 'ACTIVITY') = (activity_id IS NOT NULL AND amount > 0)),
    CHECK ((source = 'PURCHASE') = (item_id IS NOT NULL AND amount < 0))
);
-- One drop per activity, one payment per item: a retried request cannot pay or charge twice.
CREATE UNIQUE INDEX gold_event_activity_uq ON gold_event (activity_id) WHERE activity_id IS NOT NULL;
CREATE UNIQUE INDEX gold_event_purchase_uq ON gold_event (user_id, item_id) WHERE item_id IS NOT NULL;
CREATE INDEX gold_event_user ON gold_event (user_id) INCLUDE (amount);

-- What a player owns, and what they wear: at most one item per slot.
CREATE TABLE player_item (
    user_id   bigint      NOT NULL REFERENCES app_user (id),
    item_id   integer     NOT NULL,
    slot      varchar(16) NOT NULL,
    equipped  boolean     NOT NULL DEFAULT false,
    bought_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, item_id),
    FOREIGN KEY (item_id, slot) REFERENCES item (id, slot)
);
CREATE UNIQUE INDEX player_item_one_per_slot ON player_item (user_id, slot) WHERE equipped;

-- A reflection after a fall: what happened, the lesson, and a reminder of the goal.
-- One per fall; writing it wins some Aura back (an ATONEMENT xp_event).
CREATE TABLE reflection (
    id            bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       bigint       NOT NULL REFERENCES app_user (id),
    fall_day      date         NOT NULL,
    what_happened varchar(500) NOT NULL,
    lesson        varchar(500) NOT NULL,
    reminder      varchar(500) NOT NULL,
    created_at    timestamptz  NOT NULL,
    UNIQUE (user_id, fall_day)
);
