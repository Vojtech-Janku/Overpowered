-- What the Dungeon says under the Flagellant saint once he is beaten.
UPDATE boss SET defeated_text = 'You restrained the saint so he can no longer harm himself. After a few hours of struggling, the blind madness that drove him to drown himself in pain and suffering dissipated from his mind. Now he can start healing the wounds he caused.'
WHERE code = 'FLAGELLANT_SAINT';
