# Load tests (HE-475)

`critical-flows.js` is a [k6](https://k6.io) test of the critical flows of the MVP: log in, see the available scooters, see my shift, reserve a scooter and start its use. Its thresholds are the SLOs of [docs/slos.md](../docs/slos.md): k6 exits with an error when one is missed. Never loosen a threshold to make a run pass.

It runs in the pipeline after each staging deployment, and by hand: [.github/workflows/load-test.yml](../.github/workflows/load-test.yml) (HE-863). CD staging calls it after its smoke checks, with the commit it deployed, so the script and its thresholds are always those of the application under test. It needs a deployed stack and takes 5 minutes. The pipeline only ever tests the staging stack on the deployment VM, and refuses to run against anything else.

## The load

| Scenario | Load |
|---|---|
| `browse` | 50 couriers for 5 minutes: each asks for their shift and the available scooters, then waits 1 s |
| `book` | each of the 50 couriers reserves a scooter and, 1 s later, starts its use, spread evenly over the 5 minutes |
| `login` | 1 log-in per second, 300 in total |

- The couriers get their access tokens before the load starts, and those requests do not count.
- Besides the SLOs, every flow must get its expected answer (201 for reserve and start use, 200 for the others) in more than 99 % of the requests, and the expected number of requests. Otherwise a run of fast refusals (4xx) would pass.
- There are only 50 reservations and 50 starts of a use, because a use cannot be ended until HE-34 is in `dev`: one error is already 2 %, above the 1 % of the SLO. Starting a use without a reservation is not in the load.

## Run it

1. Install [k6](https://grafana.com/docs/k6/latest/set-up/install-k6/). `DEMO_PASSWORD` must be set in the `.env` of the stack.
2. Prepare the data **before every run**, on the machine where the stack runs:

   ```bash
   ./load-tests/prepare.sh
   ```

   It creates (or resets) a store of its own, "Load test", with 50 available scooters, 50 couriers on shift for the next 2 hours and 50 open delivery orders 1.5 km away (HE-215), open for 1 hour: run the test within that hour. The demo data is not touched. The first time, it restarts the backend, which then creates the identities of the couriers in Keycloak.
3. Run the test, from another machine when the stack is on the deployment VM:

   ```bash
   cd load-tests
   mkdir -p results
   read -rs DEMO_PASSWORD && export DEMO_PASSWORD
   BASE_URL=http://localhost:8080 K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/report.html k6 run critical-flows.js
   ```

4. Delete the data when it is no longer needed, for example before a demo (the operator sees the "Load test" store):

   ```bash
   ./load-tests/prepare.sh clean
   ```

`results/` gets the table of the SLOs (`summary.md`), every metric (`summary.json`) and the HTML report (`report.html`). It is not committed. In the pipeline, `summary.md` and `summary.json` are kept as the workflow artifact `k6-summary`. `DURATION_S=60` makes a short run, to check the script only: the SLOs are for 5 minutes.

## Against the deployment VM

Use the workflow: Actions → Load test → Run workflow, from `dev`. It tests the staging stack (port 8082) with the scripts of the revision staging runs, and keeps the summary. Production (port 8080) is never a target of a load test.

By hand, only against staging, and only from the University network. `prepare.sh` reads its SQL from `sql/` next to it, so copy the folder of the revision that staging runs to the VM first:

```bash
scp -r load-tests <user>@deti-tqs-19.ua.pt:/tmp/load-tests
ssh <user>@deti-tqs-19.ua.pt 'sudo PROJECT=hipereats-staging BASE_URL=http://localhost:8082 /tmp/load-tests/prepare.sh'
```

Then run k6 on your machine with `BASE_URL=http://deti-tqs-19.ua.pt:8082`, and delete the data with the same `ssh` command followed by `clean` (`.../prepare.sh clean`). Tell the team before: the first `prepare.sh` restarts the staging backend, and the load shares the VM with production and with whoever is using it.

To keep a run as evidence for the QA Manual, copy its three files to `docs/load-tests/<yyyy-mm-dd>/`.

## The other SLOs: SLO2, SLO3 and SLO4 (HE-862)

| SLO | Script | Load |
|---|---|---|
| SLO2, telemetry lag | `telemetry-lag.sh` | the simulator at 12 readings/s (30 scooters, one reading each 2.5 s), for 5 minutes |
| SLO3, no double booking | `other-slos.js` | 50 couriers start a use of the scooter `LT-01` at the same moment: 1 gets 201 and 49 get 409 |
| SLO4, dashboard and reports | `other-slos.js` | 20 users for 5 minutes: each opens the operator dashboard, the usage report of 30 days and the technology metrics, then waits 1 s |

Like the test of the critical flows, they never run against production (HE-863): use a development machine, or staging on the deployment VM.

### On a development machine

The technology metrics need Prometheus, so start the stack with `docker-compose.prod.yml`. Use these commands here only, **never on the VM**: there, the project `hipereats` and that file are production.

1. Raise the rate of the simulator:

   ```bash
   SIMULATOR_TELEMETRYINTERVAL=2500ms docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d simulator
   ```

2. Prepare the data **before every run**, with 30 days of ended uses for the usage report, and run the test within the hour:

   ```bash
   ./load-tests/prepare.sh history
   ```

3. Run both at the same time:

   ```bash
   mkdir -p load-tests/results
   ./load-tests/telemetry-lag.sh > load-tests/results/telemetry-lag.md
   ```

   ```bash
   cd load-tests
   read -rs DEMO_PASSWORD && export DEMO_PASSWORD
   K6_WEB_DASHBOARD=true K6_WEB_DASHBOARD_EXPORT=results/other-slos.html k6 run other-slos.js
   ```

4. Run the command of step 1 again without the variable, and `./load-tests/prepare.sh clean`.

### On staging, on the deployment VM

Every command names the project `hipereats-staging`. Check first that no staging deployment or load test of the pipeline is in progress: it uses the same couriers and scooters.

1. On the VM, in the checkout of staging, raise the rate of its simulator:

   ```bash
   sudo SIMULATOR_TELEMETRYINTERVAL=2500ms docker compose -p hipereats-staging --env-file /srv/hipereats/staging.env \
     -f docker-compose.yml -f docker-compose.staging.yml up -d --no-deps --no-build simulator
   ```

2. Copy `load-tests/` to the VM, as in [Against the deployment VM](#against-the-deployment-vm), and there prepare the data and measure the telemetry lag:

   ```bash
   sudo PROJECT=hipereats-staging BASE_URL=http://localhost:8082 /tmp/load-tests/prepare.sh history
   sudo PROJECT=hipereats-staging /tmp/load-tests/telemetry-lag.sh
   ```

3. Within the hour, run k6 on your machine. Staging has no Prometheus, so leave the technology metrics out: the summary says they were not measured.

   ```bash
   cd load-tests
   mkdir -p results
   read -rs DEMO_PASSWORD && export DEMO_PASSWORD
   BASE_URL=http://deti-tqs-19.ua.pt:8082 PAGES=operator_dashboard,usage_report k6 run other-slos.js
   ```

4. On the VM, run the command of step 1 again without the variable, and delete the data:

   ```bash
   sudo PROJECT=hipereats-staging BASE_URL=http://localhost:8082 /tmp/load-tests/prepare.sh clean
   ```

### Results

Both fail when an SLO is missed. `telemetry-lag.sh` also fails below 10 readings/s; its p95 is the limit of a bucket of the timer, so the real value is at most that. The `results/` are `telemetry-lag.md`, `other-slos.md`, `other-slos.json` and `other-slos.html`.
