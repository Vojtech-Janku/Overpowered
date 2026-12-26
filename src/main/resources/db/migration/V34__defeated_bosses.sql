-- What the page tells about a boss once it is beaten, in place of its tagline, until the next
-- boss comes. NULL while the owner has not written it: the tagline stays.
ALTER TABLE boss ADD COLUMN defeated_text varchar(512);
