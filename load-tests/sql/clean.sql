-- Deletes the data of the k6 load test (HE-475, HE-863), for example before a demo: its couriers (their
-- shifts and bookings go with them), its delivery orders, the tickets and unlock commands of its
-- scooters, its scooters and its store. Runs after check.sql, which lists the names and checks that they are its own.

DELETE FROM user_accounts WHERE email IN (SELECT email FROM load_couriers);
DELETE FROM delivery_orders WHERE store_id = (SELECT id FROM stores WHERE name = 'Load test');
DELETE FROM unlock_commands WHERE scooter_code IN (
    SELECT code FROM scooters
    WHERE code IN (SELECT code FROM load_scooters)
      AND store_id = (SELECT id FROM stores WHERE name = 'Load test')
);
DELETE FROM maintenance_tickets WHERE scooter_code IN (
    SELECT code FROM scooters
    WHERE code IN (SELECT code FROM load_scooters)
      AND store_id = (SELECT id FROM stores WHERE name = 'Load test')
);
DELETE FROM scooters
WHERE code IN (SELECT code FROM load_scooters)
  AND store_id = (SELECT id FROM stores WHERE name = 'Load test');
DELETE FROM stores WHERE name = 'Load test';
