-- V39 - a forgotten password: a player can add an email, and a link sent to it sets a new password.

-- Only a confirmed address: until then it is in account_link alone. Not unique: one person may
-- have two players, and "that email is taken" would tell a stranger who plays.
ALTER TABLE app_user ADD COLUMN email varchar(254);
CREATE INDEX app_user_email ON app_user (lower(email)) WHERE email IS NOT NULL;

-- The links sent by email. Whoever has one can use it, so the table keeps only its hash: a leaked
-- backup opens no account.
CREATE TABLE account_link (
    token_hash char(64)    PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES app_user (id),
    purpose    varchar(16) NOT NULL CHECK (purpose IN ('CONFIRM_EMAIL', 'RESET_PASSWORD')),
    -- Where it was sent. NULL for a link made on the server by deploy/reset-link.sh.
    email      varchar(254),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    -- Used, or replaced by something newer: either way it no longer works.
    ended_at   timestamptz
);
CREATE INDEX account_link_user ON account_link (user_id, purpose);
CREATE INDEX account_link_email ON account_link (lower(email), created_at);
