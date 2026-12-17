#!/usr/bin/env bash
# Data of the k6 load test (HE-475): a store of its own with 50 available scooters and 50 couriers on
# shift. Run it before every run, on the machine where the stack runs: each run leaves the scooters in
# use. It only touches its own store, scooters (LT-01 to LT-50) and couriers (load.courier01 to 50).
#
#   ./prepare.sh          create or reset the data
#   ./prepare.sh clean    delete it, for example before a demo
#
# PROJECT is the Compose project (hipereats) and BASE_URL the backend, seen from this machine.
set -euo pipefail

PROJECT="${PROJECT:-hipereats}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
BACKEND="$PROJECT-backend-1"
COURIERS="email LIKE 'load.courier__@demo.hipereats.test'"

sql() {
  docker exec -i "$PROJECT-db-1" \
    sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -qAt -v ON_ERROR_STOP=1 --single-transaction'
}

# The battery of the scooters, which the fleet simulator does not know. Retained, so the backend gets
# it again after a restart. An empty retained message deletes the previous one.
publish_battery() {
  docker exec -e CLEAN="${1:-}" "$PROJECT-mosquitto-1" sh -c '
    now=$(date -u +%Y-%m-%dT%H:%M:%S.000Z)
    for n in $(seq -w 1 50); do
      topic="hipereats/scooters/LT-$n/telemetry"
      if [ -n "$CLEAN" ]; then
        mosquitto_pub -r -n -t "$topic"
      else
        mosquitto_pub -r -q 1 -t "$topic" -m "{\"scooterCode\":\"LT-$n\",\"timestamp\":\"$now\",\"batteryPercent\":100,\"latitude\":40.6405,\"longitude\":-8.6538,\"locked\":true,\"fault\":null}"
      fi
    done'
}

if [ "${1:-}" = clean ]; then
  # The shifts and bookings of a courier go with the account, but maintenance tickets stay on the scooter.
  sql <<SQL
DELETE FROM user_accounts WHERE $COURIERS;
CREATE TEMP TABLE load_stores AS SELECT DISTINCT store_id FROM scooters WHERE code = 'LT-01';
DELETE FROM delivery_orders WHERE store_id IN (SELECT store_id FROM load_stores);
DELETE FROM maintenance_tickets WHERE scooter_code IN (
  SELECT code FROM scooters WHERE code ~ '^LT-[0-9]{2}$' AND store_id IN (SELECT store_id FROM load_stores)
);
DELETE FROM scooters WHERE code ~ '^LT-[0-9]{2}$' AND store_id IN (SELECT store_id FROM load_stores);
DELETE FROM stores WHERE id IN (SELECT store_id FROM load_stores);
SQL
  publish_battery clean
  echo "Load test data deleted (the 50 identities stay in Keycloak: without an account they cannot log in)."
  exit 0
fi

if ! docker exec "$BACKEND" sh -c 'test -n "$DEMO_PASSWORD"'; then
  echo "DEMO_PASSWORD is empty in the .env of $PROJECT: the couriers could not log in." >&2
  exit 1
fi

# Prints how many accounts are new.
new_accounts=$(sql <<SQL
WITH store AS (
    INSERT INTO stores (name, fleet_capacity)
    SELECT 'Load test', 50 WHERE NOT EXISTS (SELECT 1 FROM scooters WHERE code = 'LT-01')
    RETURNING id
)
INSERT INTO scooters (code, type, state, store_id)
SELECT 'LT-' || lpad(n::text, 2, '0'), 'STANDARD', 'AVAILABLE', store.id
FROM store CROSS JOIN generate_series(1, 50) AS n;

WITH created AS (
    INSERT INTO user_accounts (email, name, role, store_id)
    SELECT 'load.courier' || lpad(n::text, 2, '0') || '@demo.hipereats.test', 'Load test courier ' || n,
           'COURIER', (SELECT store_id FROM scooters WHERE code = 'LT-01')
    FROM generate_series(1, 50) AS n
    ON CONFLICT (email) DO NOTHING
    RETURNING id
)
SELECT count(*) FROM created;

-- Undo the previous run: the bookings go with the shifts they were made in.
DELETE FROM shifts WHERE courier_id IN (SELECT id FROM user_accounts WHERE $COURIERS);
UPDATE scooters SET state = 'AVAILABLE' WHERE code ~ '^LT-[0-9]{2}$';

-- On shift for the next 2 hours, whatever the time of the run (BR3).
INSERT INTO shifts (courier_id, starts_at, ends_at)
SELECT id, now() - interval '1 minute', now() + interval '2 hours' FROM user_accounts WHERE $COURIERS;

-- One delivery order for each courier, 1.5 km away (a standard scooter serves it, BR14), as the order
-- generator would send them (HE-215). Open for an hour: run the test within that hour.
DELETE FROM delivery_orders WHERE external_id LIKE 'load-test-%';
INSERT INTO delivery_orders (external_id, store_id, delivery_address, latitude, longitude, distance_km, created_at)
SELECT 'load-test-' || n, (SELECT store_id FROM scooters WHERE code = 'LT-01'), 'Load test street ' || n,
       40.6540, -8.6538, 1.50, now()
FROM generate_series(1, 50) AS n;
SQL
)

# The backend creates the identities of the new demo accounts in Keycloak when it starts (HE-477).
if [ "$new_accounts" -gt 0 ]; then
  echo "$new_accounts new couriers: restarting $BACKEND to create their identities..."
  docker restart "$BACKEND" >/dev/null
fi
publish_battery

# The password goes through standard input, so it shows neither here nor in the list of processes.
log_in_last_courier() {
  docker exec "$BACKEND" printenv DEMO_PASSWORD |
    sed 's/[\\"]/\\&/g; s/.*/{"email":"load.courier50@demo.hipereats.test","password":"&"}/' |
    curl --fail --silent --output /dev/null --max-time 5 \
      -H 'Content-Type: application/json' --data-binary @- "$BASE_URL/api/v1/sessions"
}

# At most 24 tries: Keycloak locks an account after 30 failed ones.
for _ in $(seq 24); do
  if log_in_last_courier; then
    echo "Ready: 50 couriers on shift until $(date -d '+2 hours' +%H:%M), 50 available scooters and 50 open orders until $(date -d '+1 hour' +%H:%M)."
    exit 0
  fi
  sleep 5
done
echo "load.courier50 cannot log in at $BASE_URL: see docker logs $BACKEND" >&2
exit 1
