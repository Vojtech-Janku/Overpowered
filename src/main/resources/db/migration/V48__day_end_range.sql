-- A day can end from ten in the evening to four in the morning. The hour counts from midnight, so
-- -2 is 22:00 of the evening before. It was 0 to 6 until now; five and six become four.
ALTER TABLE app_user DROP CONSTRAINT app_user_day_ends_at_check;
UPDATE app_user SET day_ends_at = 4 WHERE day_ends_at > 4;
ALTER TABLE app_user ADD CONSTRAINT app_user_day_ends_at_check CHECK (day_ends_at BETWEEN -2 AND 4);
