-- The items the Agora stopped selling (V24) stayed with whoever had bought one, but they have no
-- picture and don't show on the avatar. They go back, for the gold paid: without the payment and the
-- item, the purchase never happened. What a boss dropped is not for sale either, but stays.
DELETE FROM gold_event payment
USING item i
WHERE i.id = payment.item_id AND NOT i.for_sale AND i.boss_code IS NULL;

DELETE FROM player_item owned
USING item i
WHERE i.id = owned.item_id AND NOT i.for_sale AND i.boss_code IS NULL;
