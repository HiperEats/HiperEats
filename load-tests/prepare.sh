#!/usr/bin/env bash
# Data of the k6 load test (HE-475): a store of its own with 50 available scooters, 50 couriers on
# shift and 50 open delivery orders (HE-215). Run it before every run, on the machine where the stack
# runs: each run leaves the scooters in use. It only touches its own store, scooters (LT-01 to LT-50),
# couriers (load.courier01 to 50) and orders (load-test-1 to 50), and stops before any change when one
# of those names belongs to someone else (sql/check.sql, HE-863).
#
#   ./prepare.sh          create or reset the data
#   ./prepare.sh history  the same, with 30 days of ended uses for the reports of other-slos.js (HE-862)
#   ./prepare.sh clean    delete it, for example before a demo
#
# PROJECT is the Compose project (hipereats) and BASE_URL the backend, seen from this machine. It reads
# its SQL from sql/ next to it, so run it from a checkout, not through a pipe.
set -euo pipefail

SQL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/sql"

PROJECT="${PROJECT:-hipereats}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
BACKEND="$PROJECT-backend-1"

# sql/check.sql and then the given scripts, in one transaction: a failed check changes nothing.
sql() {
  (cd "$SQL_DIR" && cat check.sql "$@") | docker exec -i "$PROJECT-db-1" \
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
  sql clean.sql
  publish_battery clean
  echo "Load test data deleted (the 50 identities stay in Keycloak: without an account they cannot log in)."
  exit 0
fi

if ! docker exec "$BACKEND" sh -c 'test -n "$DEMO_PASSWORD"'; then
  echo "DEMO_PASSWORD is empty in the .env of $PROJECT: the couriers could not log in." >&2
  exit 1
fi

# Prints how many accounts are new.
scripts=(reset.sql)
if [ "${1:-}" = history ]; then
  scripts+=(history.sql)
fi
new_accounts=$(sql "${scripts[@]}")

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
