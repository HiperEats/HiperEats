-- The names of the k6 load test data (HE-475, HE-863), and the check that they belong to it. prepare.sh
-- runs it before reset.sql and before clean.sql, in the same transaction: those two only touch the store
-- "Load test", its 50 scooters (LT-01 to LT-50), its 50 couriers (load.courier01 to 50) and its 50
-- delivery orders (load-test-1 to 50, HE-215), listed here.
--
-- It stops the transaction before any change when one of those names belongs to someone else (HE-863
-- review): another store with a scooter LT-01 to LT-50 or an order load-test-1 to 50, a load test
-- courier of another store or role, or a store of the chain also called "Load test" with other
-- scooters. Checked by LoadTestDataIT.

-- Dropped at the end of the transaction of prepare.sh.
CREATE TEMP TABLE load_scooters ON COMMIT DROP AS
SELECT 'LT-' || lpad(n::text, 2, '0') AS code FROM generate_series(1, 50) AS n;
CREATE TEMP TABLE load_couriers ON COMMIT DROP AS
SELECT 'load.courier' || lpad(n::text, 2, '0') || '@demo.hipereats.test' AS email FROM generate_series(1, 50) AS n;
CREATE TEMP TABLE load_orders ON COMMIT DROP AS
SELECT 'load-test-' || n AS external_id FROM generate_series(1, 50) AS n;

DO $$
DECLARE
    load_store BIGINT;
    clash TEXT;
BEGIN
    IF (SELECT count(*) FROM stores WHERE name = 'Load test') > 1 THEN
        RAISE EXCEPTION 'More than one store is called Load test: not touching any of them.';
    END IF;
    SELECT id INTO load_store FROM stores WHERE name = 'Load test';

    SELECT code INTO clash FROM scooters
    WHERE store_id = load_store AND code NOT IN (SELECT code FROM load_scooters) LIMIT 1;
    IF clash IS NOT NULL THEN
        RAISE EXCEPTION 'The store Load test has the scooter %, which is not one of the load test: not touching it.', clash;
    END IF;

    SELECT code INTO clash FROM scooters
    WHERE code IN (SELECT code FROM load_scooters) AND store_id IS DISTINCT FROM load_store LIMIT 1;
    IF clash IS NOT NULL THEN
        RAISE EXCEPTION 'The scooter % belongs to another store than Load test: not touching it.', clash;
    END IF;

    SELECT external_id INTO clash FROM delivery_orders
    WHERE external_id IN (SELECT external_id FROM load_orders) AND store_id IS DISTINCT FROM load_store LIMIT 1;
    IF clash IS NOT NULL THEN
        RAISE EXCEPTION 'The delivery order % belongs to another store than Load test: not touching it.', clash;
    END IF;

    SELECT email INTO clash FROM user_accounts
    WHERE email IN (SELECT email FROM load_couriers)
      AND (role <> 'COURIER' OR store_id IS DISTINCT FROM load_store) LIMIT 1;
    IF clash IS NOT NULL THEN
        RAISE EXCEPTION 'The account % is not a courier of the store Load test: not touching it.', clash;
    END IF;
END
$$;
