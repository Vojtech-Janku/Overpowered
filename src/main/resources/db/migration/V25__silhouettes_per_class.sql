-- Each class has its own four silhouettes now, so the old eight mean nothing: every player picks
-- again on the next visit to the Aura Farm, from the four of their class.
UPDATE app_user SET silhouette = NULL;

-- The column's CHECK from V10 had no name of its own, so Postgres named it after the table and the column.
ALTER TABLE app_user DROP CONSTRAINT app_user_silhouette_check;
ALTER TABLE app_user ADD CONSTRAINT app_user_silhouette_check CHECK (silhouette BETWEEN 1 AND 4);
