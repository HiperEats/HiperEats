# Service Level Objectives (HE-492)

The targets for the critical flows of the MVP and how each one is checked. The k6 thresholds (HE-475) and the
dashboards and alerts (HE-478) use the values of this page: change a value here first, then there. SLO1 to SLO5
come from the specification, so they are changed there before here.

**Source** says where each value comes from:

- **Spec:** section 4.2 of the [Product Specification](HiperEats%20-%20Product%20Specification%20report.pdf), not
  changed here.
- **Agreed:** not in the specification; proposed in HE-492 and agreed with the Product Owner on 9 Dec 2026.

Measurement details marked **(proposal)** are for HE-475 and HE-478 to confirm.

## Critical flows

| Flow | Endpoint | p95 latency | Server errors (5xx) | Source |
|---|---|---|---|---|
| Start use | `POST /api/v1/bookings` | < 500 ms (SLO1) | < 1 % (SLO5) | Spec |
| Log in | `POST /api/v1/sessions` | < 1 s (SLO6) | < 1 % (SLO6) | Agreed |
| See available scooters | `GET /api/v1/scooters?available=true&deliveryDistanceKm=<km>` | < 500 ms (SLO7) | < 1 % (SLO7) | Agreed |
| See my shift | `GET /api/v1/couriers/me/shift` | < 500 ms (SLO7) | < 1 % (SLO7) | Agreed |

| | Target | Window | Source |
|---|---|---|---|
| Availability of the backend (SLO8) | ≥ 98 % (at most about 3 h 20 min down) | 7 days | Agreed |

- **Load:** 50 concurrent users for 5 minutes. The specification sets it for SLO1 and SLO5; the same load was
  agreed for SLO6 and SLO7. The 50 users get their access token, which lasts 8 hours, before the test. Logging in
  is measured by its own scenario at the same time, 1 log-in per second (300 in total), because with only 50 a
  single error is already 2 % (agreed with the Product Owner too).
- **Where:** k6 runs against the deployment VM, from another machine. It needs its own test accounts and scooters,
  not those of the demo: the uses it starts stay in use until a use can be ended (HE-34).
- **Window:** latency and errors are measured over the 5 minutes of the load test, and over the last 5 minutes in
  Prometheus **(proposal)**.
- **Errors:** refusals (4xx, such as 409 and 422) are correct answers and do not count (spec, SLO5). In k6, a
  request with no answer counts as an error **(proposal)**.
- **Why logging in has more time:** it is the only flow that calls Keycloak each time, once per log-in, to check a
  password hash that is slow on purpose, and the VM has 2 CPUs. The other flows check the access token in the
  backend, with the public keys of Keycloak, which it keeps for 5 minutes.
- SLO1 also covers reserving a scooter (HE-33) and ending a use (HE-34), with the same target, once they are in
  `dev`.

## Other SLOs of the specification

Not part of the four flows, and not changed here:

| SLO | Target | Checked by (HE-862) |
|---|---|---|
| SLO2 | p95 telemetry lag < 5 s at 10 readings/s | `load-tests/telemetry-lag.sh`, from the timer `hipereats.telemetry.lag` (HE-478), with the simulator at 12 readings/s (6 by default) |
| SLO3 | 50 concurrent requests for the same scooter: 1 accepted, 49 refused with 409 | `DoubleBookingIT`, in CI, and `load-tests/other-slos.js` on a running stack, both with `POST /api/v1/bookings` |
| SLO4 | p95 of the operator dashboard and reports < 1 s with 20 concurrent users | `load-tests/other-slos.js`: `GET /api/v1/stores/fleet-state`, `/api/v1/reports/usage` (30 days, 6000 uses) and `/api/v1/reports/performance` |

Results of 17 Dec 2026 ([docs/load-tests/2026-12-17](load-tests/2026-12-17/README.md)): the three SLOs were met on the
deployment VM, against staging, except for `/api/v1/reports/performance`, which needs Prometheus and was measured only
on a development machine ([16 Dec](load-tests/2026-12-16/README.md)), where it met SLO4.

## How they are measured

### k6 (HE-475)

Tag each request with its flow (`tags: { flow: 'login' }`) and count the errors in a custom `Rate`, `server_errors`,
true when the status is 0 (no answer) or 500 and above. The tags of a request do not reach a custom metric, so give
the flow again: `serverErrors.add(failed, { flow: 'login' })`. Without it, the threshold has no samples and always
passes. The built-in `http_req_failed` does not fit: by default it also counts 4xx.

| Flow | Thresholds |
|---|---|
| `start_use` | `http_req_duration{flow:start_use}`: `p(95)<500`; `server_errors{flow:start_use}`: `rate<0.01` |
| `login` | `http_req_duration{flow:login}`: `p(95)<1000`; `server_errors{flow:login}`: `rate<0.01` |
| `available_scooters` | `http_req_duration{flow:available_scooters}`: `p(95)<500`; `server_errors{flow:available_scooters}`: `rate<0.01` |
| `my_shift` | `http_req_duration{flow:my_shift}`: `p(95)<500`; `server_errors{flow:my_shift}`: `rate<0.01` |

Availability has no k6 threshold: a 5-minute test cannot measure it.

A run of refused requests proves nothing: 4xx answers pass every threshold of the table. Each flow also needs a
threshold on its expected answer (201 for start use, 200 for the others), such as `checks{flow:login}`: `rate>0.99`
**(proposal)**; `check()` takes the flow as a tag too, in its third argument.

Start use needs 50 couriers on shift, each with no active booking (BR3, BR4), and 50 available scooters of their
stores (BR6) that report their battery. The demo data has only 6 couriers, with shifts from 11:00 to 15:00 and from
18:00 to 22:00, and 24 available scooters. Until a use can be ended (HE-34), each courier starts only one, so a run
has at most 50 accepted starts: report that number with the result, because one error is then already 2 %.

### Prometheus (HE-478)

The backend already measures every request with the Micrometer timer `http.server.requests` (tags `method`, `uri`,
`status`, `outcome`), but does not expose it. HE-478 has to:

- add `micrometer-registry-prometheus`, expose `/actuator/prometheus` and let Prometheus read it
  (`SecurityConfiguration` leaves only `/actuator/health` of Actuator open without a token);
- publish the histogram, with a bucket at each target:
  `management.metrics.distribution.percentiles-histogram.http.server.requests=true` and
  `management.metrics.distribution.slo.http.server.requests=500ms,1s`.

Alert conditions, true when the SLO is broken. They are written for start use; the other flows change `method`,
`uri` and the limit. HE-478 has to check them on a running Prometheus.

```promql
# p95 latency: 0.5 for start use, available scooters and my shift; 1 for log in
histogram_quantile(0.95, sum by (le) (
  rate(http_server_requests_seconds_bucket{method="POST", uri="/api/v1/bookings"}[5m]))) > 0.5

# Server errors of one flow
sum(rate(http_server_requests_seconds_count{method="POST", uri="/api/v1/bookings", status=~"5.."}[5m]))
  / sum(rate(http_server_requests_seconds_count{method="POST", uri="/api/v1/bookings"}[5m])) > 0.01

# Server errors of the whole API
sum(rate(http_server_requests_seconds_count{uri!~"/actuator.*", status=~"5.."}[5m]))
  / sum(rate(http_server_requests_seconds_count{uri!~"/actuator.*"}[5m])) > 0.01

# Availability over the last 7 days
avg_over_time(up{job="hipereats-backend"}[7d]) < 0.98
```

- The alert on the whole API is needed besides the ones per flow: when a token cannot be checked, the 503 is
  recorded with `uri="UNKNOWN"`, not with the path of the flow. That happens while the database is down, and while
  Keycloak is down once the backend has to fetch its keys again. A log-in that fails because Keycloak is down
  counts under `/api/v1/sessions`.
- To warn while the backend is down, instead of when the week is lost: `up{job="hipereats-backend"} == 0` for 2
  minutes **(proposal)**, which leaves time for the restart of a deployment.
- `up` says that the backend answers. With the database or Keycloak down it can still be 1; that shows in the
  errors.
- With little traffic, one error is already above 1 %. To alert only from the second one, add
  `and sum(increase(<5xx series>[5m])) >= 2` to the two error conditions **(proposal)**. `rate()` and `increase()`
  do not see the first error of a new series.
- With no 5xx yet, the error rate has no data instead of 0. On dashboards, use
  `(sum(rate(<5xx series>[5m])) or vector(0))` as the numerator.
- Prometheus runs on the same VM (HE-478), so an outage of the VM leaves no samples and does not lower the result:
  SLO8 covers the backend, not the VM. With less than 7 days of data, report the period it covers.
- k6 measures at the client, with the network; Prometheus measures inside the backend, so its values are usually lower.

### Technology metrics page (HE-485)

The chain manager and the admin see the current values on the page *Technology metrics*
(`GET /api/v1/reports/performance`), over the last 5 minutes: the p95 latency and the share of server errors of each
flow above, the p95 latency of the reports (SLO4, without the page itself, which waits for Prometheus), the share of server errors of the whole API and the p95
telemetry lag. The backend reads them from Prometheus (`PROMETHEUS_URL`, set only in `docker-compose.prod.yml`; see
`docs/deployment.md`) with the expressions of the alerts, all at once within 5 seconds.

- **Limits:** in `PlatformSlo`, in the unit of the page. `SloAlertsAgreementTest` fails when a query or a limit of
  the page differs from its alert in `infra/prometheus/slo-alerts.yml`.
- **Highlight:** a value above its limit, compared as the page shows it (2 decimals). A value at the limit meets
  the SLO, as in the alerts, so the page shows the limit as "≤".
- **Differences from the alerts:** the page shows the share of errors as it is, from the first error; the alerts
  wait for a second error in the 5 minutes, so as not to fire for a single one. With no requests in the window a
  metric has no value and the page says so, instead of saying the SLO is met.
- **A query that fails:** if Prometheus refuses one query or does not answer it within the 5 seconds, only that
  metric has no value (the backend logs a warning); the page answers 503 only when no query can be read.
- **Its own errors:** while Prometheus is down the page answers 503. Those 503 are left out of the errors of the
  whole API, on the page, in `ApiServerErrors` and on the dashboard; any other answer of the page counts, so a 500
  of it is still an error of the API.

## Open points

- The QA Manual (T5 in section 1, and section 5.4) still has the SLOs of the specification under review in HE-52.
  That task is done and the specification says they were confirmed in iteration 2. Daniel corrects both places in
  HE-475, which updates the same parts of the manual with the k6 results.
- SLO6 to SLO8 are not in the specification yet: add them to section 4.2.
- `/api/v1/reports/performance` (SLO4) was not measured on the deployment VM: staging has no Prometheus, and production
  is never a target of a load test (HE-863).
- If HE-475 or HE-862 misses a target, the team and the Product Owner
  decide whether to improve the platform or change the target; the threshold is never loosened just to pass.
