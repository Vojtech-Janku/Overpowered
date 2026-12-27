-- V41 - a player can log in with their confirmed email, so an address belongs to one player.

-- Where two players had confirmed the same one, the first keeps it.
UPDATE app_user later SET email = NULL
WHERE EXISTS (SELECT 1 FROM app_user first WHERE lower(first.email) = lower(later.email) AND first.id < later.id);

DROP INDEX app_user_email;
CREATE UNIQUE INDEX app_user_email ON app_user (lower(email));
