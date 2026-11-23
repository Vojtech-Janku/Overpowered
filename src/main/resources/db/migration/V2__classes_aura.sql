-- V2: aura stat, classes

CREATE TABLE player_class (
    code varchar(16)  PRIMARY KEY,
    name varchar(32) NOT NULL
);

ALTER TABLE app_user ADD COLUMN class_code varchar(16) NOT NULL REFERENCES player_class (code);

INSERT INTO stat (code, name) VALUES
    ('AURA', 'Aura');

INSERT INTO player_class (code, name) VALUES
    ('FIGHTER', 'Fighter'),
    ('SORCERER', 'Sorcerer'),
    ('BARD',  'Bard');