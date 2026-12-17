#!/usr/bin/env bash
# SLO2 (HE-862): the p95 of the telemetry lag is below 5 s at 10 readings per second. It reads the timer
# hipereats.telemetry.lag of the backend (HE-478) before and after the measurement, so only the readings
# in between count. Run it on the machine where the stack runs, with the simulator at 10 readings/s or
# more (load-tests/README.md). It fails when the lag is too high or the readings are too few.
#
#   ./telemetry-lag.sh [seconds]    300 by default
#
# PROJECT is the Compose project (hipereats). On the deployment VM that is production, never a target of a
# load test (HE-863): use PROJECT=hipereats-staging there.
set -euo pipefail

SECONDS_MEASURED="${1:-300}"
BACKEND="${PROJECT:-hipereats}-backend-1"
MAX_LAG_S=5
MIN_READINGS_PER_S=10

# The time and the buckets of the timer. The port of the metrics is not published, and the image has no
# curl: ask it with bash from inside the container.
buckets() {
  date +%s.%N
  docker exec "$BACKEND" bash -c '
    exec 3<>/dev/tcp/localhost/8090
    printf "GET /actuator/prometheus HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3
    cat <&3' | tr -d '\r' | grep '^hipereats_telemetry_lag_seconds_bucket'
}

before=$(buckets)
sleep "$SECONDS_MEASURED"
after=$(buckets)

# Each bucket counts the readings with a lag up to its limit (le), so the p95 is at most the limit of the
# first bucket with 95 % of the readings.
awk -F'"' -v max_lag="$MAX_LAG_S" -v min_rate="$MIN_READINGS_PER_S" -v now="$(date -u +%Y-%m-%dT%H:%M:%SZ)" '
  !/^hipereats/ { time[++snapshot] = $0; next }
  { split($3, value, " "); count[snapshot, $2] = value[2] }
  snapshot == 2 { limit[++n] = $2 }
  END {
    total = count[2, "+Inf"] - count[1, "+Inf"]
    for (i = 1; i <= n && total > 0 && p95 == ""; i++) {
      if (count[2, limit[i]] - count[1, limit[i]] >= 0.95 * total) p95 = limit[i]
    }
    elapsed = time[2] - time[1]
    rate = total / elapsed
    ok = p95 != "" && p95 != "+Inf" && p95 + 0 < max_lag && rate >= min_rate
    print "# Telemetry lag, SLO2 (HE-862)\n"
    printf "%s, %.0f s\n\n", now, elapsed
    print "| Readings | Readings per second | Needed | p95 of the lag | SLO | Result |"
    print "|---|---|---|---|---|---|"
    printf "| %d | %.1f | ≥ %d | ≤ %s s | < %d s | %s |\n", total, rate, min_rate, \
      (p95 == "" ? "-" : p95), max_lag, (ok ? "pass" : "**FAIL**")
    exit !ok
  }' <<<"$before
$after"
