-- V51 - "Continue with Google": a player can log in with a Google account, with or without a password.

-- Google's own id of the account. It never changes, while the account's email can.
ALTER TABLE app_user ADD COLUMN google_id varchar(255) UNIQUE;

-- A player who registered through Google has no password until they set one.
ALTER TABLE app_user ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE app_user ADD CONSTRAINT app_user_can_log_in CHECK (password_hash IS NOT NULL OR google_id IS NOT NULL);
