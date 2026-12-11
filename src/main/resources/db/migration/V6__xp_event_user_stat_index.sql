-- V6 - user_id, stat index on xp_event for better performance

CREATE INDEX xp_event_user_stat ON xp_event (user_id, stat) INCLUDE (amount);