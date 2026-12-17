-- Creates or resets the data of the k6 load test (HE-475, HE-863): the store "Load test", its 50
-- available scooters, its 50 couriers, on shift for the next 2 hours, and one open delivery order for
-- each. Prints how many courier accounts are new. Runs after check.sql, which lists the names and checks
-- that they are free.

INSERT INTO stores (name, fleet_capacity)
SELECT 'Load test', 50 WHERE NOT EXISTS (SELECT 1 FROM stores WHERE name = 'Load test');

INSERT INTO scooters (code, type, state, store_id)
SELECT code, 'STANDARD', 'AVAILABLE', (SELECT id FROM stores WHERE name = 'Load test')
FROM load_scooters
ON CONFLICT (code) DO NOTHING;

WITH created AS (
    INSERT INTO user_accounts (email, name, role, store_id)
    SELECT email, 'Load test courier ' || ltrim(substring(email FROM 13 FOR 2), '0'), 'COURIER',
           (SELECT id FROM stores WHERE name = 'Load test')
    FROM load_couriers
    ON CONFLICT (email) DO NOTHING
    RETURNING id
)
SELECT count(*) FROM created;

-- Undo the previous run: the bookings go with the shifts they were made in.
DELETE FROM shifts WHERE courier_id IN (
    SELECT id FROM user_accounts WHERE email IN (SELECT email FROM load_couriers)
);
UPDATE scooters SET state = 'AVAILABLE'
WHERE code IN (SELECT code FROM load_scooters)
  AND store_id = (SELECT id FROM stores WHERE name = 'Load test');

-- On shift for the next 2 hours, whatever the time of the run (BR3).
INSERT INTO shifts (courier_id, starts_at, ends_at)
SELECT id, now() - interval '1 minute', now() + interval '2 hours'
FROM user_accounts WHERE email IN (SELECT email FROM load_couriers);

-- One delivery order for each courier, 1.5 km away (a standard scooter serves it, BR14), as the order
-- generator would send them (HE-215). Open for an hour: run the test within that hour.
DELETE FROM delivery_orders
WHERE external_id IN (SELECT external_id FROM load_orders)
  AND store_id = (SELECT id FROM stores WHERE name = 'Load test');
INSERT INTO delivery_orders (external_id, store_id, delivery_address, latitude, longitude, distance_km, created_at)
SELECT external_id, (SELECT id FROM stores WHERE name = 'Load test'),
       'Load test street ' || substring(external_id FROM 11), 40.6540, -8.6538, 1.50, now()
FROM load_orders;
