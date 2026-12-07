-- Demo data of the fleet and the accounts (HE-477). A Flyway callback, like the demo shifts: it runs
-- after every migration where db/demo is one of Flyway's locations (Docker Compose, also on the
-- deployment server). It runs before afterMigrate__demo_shifts.sql (Flyway runs them in order of
-- name), so the demo couriers get their shifts at the same start.
--
-- It only adds what is missing: a store, scooter or account that already exists is kept as it is,
-- with the changes the users made in the demo. Synthetic data only.

-- The stores of the fleet simulator (simulator/src/main/resources/application.yml). A store is
-- found by its name. Capacity 12: their 10 scooters, and room for the operator to register more.
INSERT INTO stores (name, fleet_capacity)
SELECT store.name, 12
FROM (VALUES ('Aveiro'), ('Ílhavo'), ('Águeda')) AS store (name)
WHERE NOT EXISTS (SELECT 1 FROM stores WHERE stores.name = store.name);

-- The 10 scooters of every store, with the codes of the simulator, so that its telemetry reaches
-- them: 01 to 07 standard, 08 to 10 long range. Most are available; 07 is in maintenance, and 10 is
-- inactive (Aveiro, Ílhavo) or retired (Águeda). Reserved and in use need a booking: not here.
INSERT INTO scooters (code, type, state, store_id)
SELECT store.code || '-' || lpad(n::text, 2, '0'),
       CASE WHEN n >= 8 THEN 'LONG_RANGE' ELSE 'STANDARD' END,
       CASE n WHEN 7 THEN 'MAINTENANCE' WHEN 10 THEN store.last_state ELSE 'AVAILABLE' END,
       (SELECT min(id) FROM stores WHERE stores.name = store.name)
FROM (VALUES ('AV', 'Aveiro', 'INACTIVE'),
             ('IL', 'Ílhavo', 'INACTIVE'),
             ('AG', 'Águeda', 'RETIRED')) AS store (code, name, last_state)
CROSS JOIN generate_series(1, 10) AS n
ON CONFLICT (code) DO NOTHING;

-- An account of every role but admin (the first admin comes from FIRST_ADMIN_EMAIL): an operator, a
-- chain manager, and at every store two couriers and a technician. Their identities in Keycloak, with
-- DEMO_PASSWORD, are created by the backend at start-up (DemoIdentitiesInitializer).
INSERT INTO user_accounts (email, name, role, store_id)
SELECT account.email, account.name, account.role,
       (SELECT min(id) FROM stores WHERE stores.name = account.store)
FROM (VALUES
        ('operator@demo.hipereats.test', 'Demo operator', 'OPERATOR', NULL),
        ('manager@demo.hipereats.test', 'Demo chain manager', 'CHAIN_MANAGER', NULL),
        ('courier1.aveiro@demo.hipereats.test', 'Aveiro courier 1', 'COURIER', 'Aveiro'),
        ('courier2.aveiro@demo.hipereats.test', 'Aveiro courier 2', 'COURIER', 'Aveiro'),
        ('technician.aveiro@demo.hipereats.test', 'Aveiro technician', 'TECHNICIAN', 'Aveiro'),
        ('courier1.ilhavo@demo.hipereats.test', 'Ílhavo courier 1', 'COURIER', 'Ílhavo'),
        ('courier2.ilhavo@demo.hipereats.test', 'Ílhavo courier 2', 'COURIER', 'Ílhavo'),
        ('technician.ilhavo@demo.hipereats.test', 'Ílhavo technician', 'TECHNICIAN', 'Ílhavo'),
        ('courier1.agueda@demo.hipereats.test', 'Águeda courier 1', 'COURIER', 'Águeda'),
        ('courier2.agueda@demo.hipereats.test', 'Águeda courier 2', 'COURIER', 'Águeda'),
        ('technician.agueda@demo.hipereats.test', 'Águeda technician', 'TECHNICIAN', 'Águeda'))
     AS account (email, name, role, store)
ON CONFLICT (email) DO NOTHING;
