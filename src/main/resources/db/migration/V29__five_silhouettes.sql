-- Each class has five silhouettes now, traced from the owner's own sheet, so the old four mean
-- nothing: every player picks again on the next visit to the Aura Farm, from the five of their class.
UPDATE app_user SET silhouette = NULL;

ALTER TABLE app_user DROP CONSTRAINT app_user_silhouette_check;
ALTER TABLE app_user ADD CONSTRAINT app_user_silhouette_check CHECK (silhouette BETWEEN 1 AND 5);
