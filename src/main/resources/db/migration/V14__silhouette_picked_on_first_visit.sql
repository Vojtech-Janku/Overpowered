-- A new player picks a silhouette on the first visit to the Aura Farm, so it is NULL until then.
-- Players who registered before keep the silhouette they have.
ALTER TABLE app_user
    ALTER COLUMN silhouette DROP DEFAULT,
    ALTER COLUMN silhouette DROP NOT NULL;
