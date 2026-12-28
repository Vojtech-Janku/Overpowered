-- V44 - a player can have a bell ring at the end of staring into a wall. Off unless they turn it on.

ALTER TABLE app_user ADD COLUMN wall_bell boolean NOT NULL DEFAULT false;
