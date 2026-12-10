-- Demo data of the fleet and the accounts (HE-477). A Flyway callback, like the demo shifts: it runs
-- after every migration where db/demo is one of Flyway's locations (Docker Compose, also on the
-- deployment server). It runs before afterMigrate__demo_shifts.sql (Flyway runs them in order of
-- name), so the demo couriers get their shifts at the same start.
--
-- It only adds what is missing: a store, scooter or account that already exists is kept as it is,
-- with the changes the users made in the demo. Synthetic data only.

-- The stores of the fleet simulator (simulator/src/main/resources/application.yml), each with its
-- 10 scooters, with the codes of the simulator so that its telemetry reaches them: 01 to 07
-- standard, 08 to 10 long range. Most are available; 07 is in maintenance, and 10 is inactive
-- (Aveiro, Ílhavo) or retired (Águeda). Reserved and in use need a booking: not here.
--
-- A demo store is the store of its scooters, never found by its name: store names are not unique,
-- and a store can be renamed. While the scooter XX-01 does not exist, the script creates a new store
-- for them, with capacity 12 (their 10 scooters and room for the operator to register more, BR13),
-- even if another store has the same name. It never adds scooters to a store it did not create.
WITH missing (code, name, last_state) AS (
    SELECT store.code, store.name, store.last_state
    FROM (VALUES ('AV', 'Aveiro', 'INACTIVE'),
                 ('IL', 'Ílhavo', 'INACTIVE'),
                 ('AG', 'Águeda', 'RETIRED')) AS store (code, name, last_state)
    WHERE NOT EXISTS (SELECT 1 FROM scooters WHERE scooters.code = store.code || '-01')
), created AS (
    INSERT INTO stores (name, fleet_capacity)
    SELECT name, 12 FROM missing
    RETURNING id, name
)
INSERT INTO scooters (code, type, state, store_id)
SELECT missing.code || '-' || lpad(n::text, 2, '0'),
       CASE WHEN n >= 8 THEN 'LONG_RANGE' ELSE 'STANDARD' END,
       CASE n WHEN 7 THEN 'MAINTENANCE' WHEN 10 THEN missing.last_state ELSE 'AVAILABLE' END,
       created.id
FROM missing
JOIN created ON created.name = missing.name
CROSS JOIN generate_series(1, 10) AS n
ON CONFLICT (code) DO NOTHING;

-- The position of each demo store, the one of the simulator, where its scooters are locked to end a
-- use (BR12, HE-34). Only a store that has none: a position the operator set is kept.
UPDATE stores
SET latitude = position.latitude, longitude = position.longitude
FROM (VALUES ('AV', 40.6405, -8.6538),
             ('IL', 40.6005, -8.6669),
             ('AG', 40.5747, -8.4483)) AS position (code, latitude, longitude)
WHERE stores.id = (SELECT store_id FROM scooters WHERE scooters.code = position.code || '-01')
  AND stores.latitude IS NULL;

-- An account of every role but admin (the first admin comes from FIRST_ADMIN_EMAIL): an operator, a
-- chain manager, and at every store two couriers and a technician. Their store is the store of the
-- scooter XX-01, so a renamed store keeps its accounts. Their identities in Keycloak, with
-- DEMO_PASSWORD, are created by the backend at start-up (DemoIdentitiesInitializer).
INSERT INTO user_accounts (email, name, role, store_id)
SELECT account.email, account.name, account.role,
       (SELECT store_id FROM scooters WHERE scooters.code = account.store_code || '-01')
FROM (VALUES
        ('operator@demo.hipereats.test', 'Demo operator', 'OPERATOR', NULL),
        ('manager@demo.hipereats.test', 'Demo chain manager', 'CHAIN_MANAGER', NULL),
        ('courier1.aveiro@demo.hipereats.test', 'Aveiro courier 1', 'COURIER', 'AV'),
        ('courier2.aveiro@demo.hipereats.test', 'Aveiro courier 2', 'COURIER', 'AV'),
        ('technician.aveiro@demo.hipereats.test', 'Aveiro technician', 'TECHNICIAN', 'AV'),
        ('courier1.ilhavo@demo.hipereats.test', 'Ílhavo courier 1', 'COURIER', 'IL'),
        ('courier2.ilhavo@demo.hipereats.test', 'Ílhavo courier 2', 'COURIER', 'IL'),
        ('technician.ilhavo@demo.hipereats.test', 'Ílhavo technician', 'TECHNICIAN', 'IL'),
        ('courier1.agueda@demo.hipereats.test', 'Águeda courier 1', 'COURIER', 'AG'),
        ('courier2.agueda@demo.hipereats.test', 'Águeda courier 2', 'COURIER', 'AG'),
        ('technician.agueda@demo.hipereats.test', 'Águeda technician', 'TECHNICIAN', 'AG'))
     AS account (email, name, role, store_code)
ON CONFLICT (email) DO NOTHING;
