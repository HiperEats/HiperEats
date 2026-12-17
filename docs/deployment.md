# Deployment

HiperEats runs on one VM of DETI, **deti-tqs-19.ua.pt** (Ubuntu 24.04, 2 CPUs, 4 GB of memory),
with the same Docker Compose file used in development ([`docker-compose.yml`](../docker-compose.yml)).
The VM is only reachable from the University of Aveiro network (on campus or through the UA VPN).

| What | Where |
|---|---|
| Web UI | http://deti-tqs-19.ua.pt:3000 |
| Backend health | http://deti-tqs-19.ua.pt:8080/actuator/health |
| Observability dashboard (Grafana) | http://deti-tqs-19.ua.pt:3002/d/hipereats-slos |
| Prometheus | only on the VM, `localhost:9090`: `ssh -L 9090:localhost:9090 <user>@deti-tqs-19.ua.pt` |
| Keycloak admin console | only on the VM, `localhost:8081`: `ssh -L 8081:localhost:8081 <user>@deti-tqs-19.ua.pt` |
| Deployments | the [CD workflow](../.github/workflows/cd.yml) runs and the `production` environment on GitHub |

## Continuous delivery (HE-190)

Every change that reaches `main` is deployed once CI has passed on it:

1. A pull request from `dev` is merged into `main`.
2. The CI workflow runs on the push to `main`.
3. When CI passes, the CD workflow starts. It runs on a **self-hosted GitHub Actions runner
   installed on the VM** (name `deti-tqs-19`, labels `self-hosted` and `hipereats-vm`). GitHub's
   own runners cannot reach a VM inside the UA network; the runner on the VM fetches its jobs from
   GitHub instead.
4. The job checks out the commit CI tested and runs
   `docker compose up --detach --build --remove-orphans --wait`, which rebuilds the images and
   replaces only the containers that changed. It adds
   [`docker-compose.prod.yml`](../docker-compose.prod.yml) to the usual file, so that every
   container starts again after a crash or a reboot of the VM. The database and Keycloak keep their data: they are
   named volumes of the Compose project `hipereats`.
5. A smoke test checks the backend health, the web UI and the observability dashboard. When one does
   not answer, the job fails and GitHub notifies the author.

To redeploy without a new commit (for example after changing the `.env`), run the CD workflow by
hand from `main` (Actions → CD → Run workflow).

Only the two CD workflows and the staging load test use the VM's runner: `cd.yml` (production),
`cd-staging.yml` (staging) and `load-test.yml` (k6 against staging, HE-863). Every other job runs on
`ubuntu-latest`. Pull requests never run on the VM. Each of them checks out into its own folder of the
runner's workspace (`production`, `staging` or `load-test`), so one never deletes the other's files.

## Staging (HE-493)

Staging runs on the same VM as production, with its own database, broker, backend, simulator and
web UI. It does not run its own Keycloak: it uses production's, with a separate realm
(`hipereats-staging`, file [`infra/keycloak/hipereats-staging-realm.json`](../infra/keycloak/hipereats-staging-realm.json)), so the staging
users and their passwords are separate from the production ones. The realm file is a copy of
[`infra/keycloak/hipereats-realm.json`](../infra/keycloak/hipereats-realm.json) with its own name and
secret: when the production realm changes, change the copy too.

Only production's Keycloak imports the staging realm: `docker-compose.prod.yml` mounts it, and the
base `docker-compose.yml` (used locally by everyone) mounts the production realm alone.

To reset the staging users alone, without touching production's: delete the realm `hipereats-staging`
in the Keycloak admin console (on the VM it is `localhost:8081`), restart the production Keycloak
(`docker compose -p hipereats restart keycloak`), then restart the staging backend
(`docker compose -p hipereats-staging restart backend`). Keycloak skips a realm it already has, so
editing the staging realm file alone changes nothing once the realm exists.

| What | Where |
|---|---|
| Web UI | http://deti-tqs-19.ua.pt:3001 |
| Backend health | http://deti-tqs-19.ua.pt:8082/actuator/health |
| Database | only on the VM, `localhost:5433` |

The [CD staging workflow](../.github/workflows/cd-staging.yml) deploys every change that reaches
`dev`, once CI has passed on it (or by hand, from `dev`). It uses the Compose project
`hipereats-staging`, the files [`docker-compose.yml`](../docker-compose.yml) and
[`docker-compose.staging.yml`](../docker-compose.staging.yml), and the environment file
`/srv/hipereats/staging.env`.

Set-up on the VM, once and in this order:

1. Add `KEYCLOAK_STAGING_CLIENT_SECRET` to the production file `/srv/hipereats/.env`, with at least 32
   random characters. Production's Compose file requires it, so the production deployment stops with
   a clear message until it is there.
2. Deploy production (CD on `main`). This creates the network `hipereats-shared`, which staging
   joins, and Keycloak imports the staging realm the first time it starts with this change. Its
   existing realm is kept.
3. Create `/srv/hipereats/staging.env` (folder mode 700, file mode 600, owner `gh-runner`), with the
   same variables as `.env.example` and these values:
   - `KEYCLOAK_CLIENT_SECRET` equal to `KEYCLOAK_STAGING_CLIENT_SECRET` of the production file;
   - its own `POSTGRES_PASSWORD`, `FIRST_ADMIN_EMAIL`, `FIRST_ADMIN_PASSWORD` and `DEMO_PASSWORD`;
   - `KEYCLOAK_ADMIN_PASSWORD`, any value: the Compose file requires it, but staging does not run
     Keycloak.
4. Run the CD staging workflow by hand from `dev` (Actions → CD staging → Run workflow). The
   automatic deployment after a push to `dev` needs a passing CI run on `dev`.

Memory is tight: the VM has 3.7 GiB of RAM and 2 CPUs for both stacks.

## Production settings

Passwords and secrets of production live only on the VM, in `/srv/hipereats/.env`, owned by the
runner's user and readable only by it, never in the repository. It has the same variables as
[`.env.example`](../.env.example), with passwords generated on the VM. Another path can be set in
the repository variable `DEPLOY_ENV_FILE`.

The first admin's email and password (`FIRST_ADMIN_EMAIL`, `FIRST_ADMIN_PASSWORD`) are in that
file: `sudo cat /srv/hipereats/.env` on the VM. So is `DEMO_PASSWORD`, the password of the demo
accounts (HE-477, [demo-data.md](demo-data.md)): add it to that file, or they cannot log in.

`KEYCLOAK_CLIENT_SECRET` is read by Keycloak only when it first imports the realm. Changing it later
requires erasing the Keycloak volume (`docker volume rm hipereats_keycloak-data`, with the stack
stopped), which also erases the users' passwords.

## Observability (HE-478)

[`docker-compose.prod.yml`](../docker-compose.prod.yml) adds three containers:

- **Prometheus** reads the metrics of the backend (`/actuator/prometheus`, on port 8090, which is not
  published: only the containers reach it) every 15 seconds, keeps
  them for 15 days (at most 2 GB, volume `prometheus-data`) and checks the alerts on the SLOs
  ([`slo-alerts.yml`](../infra/prometheus/slo-alerts.yml)). It has no log-in, so only the VM can reach it.
- **Grafana** shows the dashboard *HiperEats - SLOs*: p95 latency and error rate of the critical
  flows, p95 telemetry lag, availability, the alerts pending or firing and the errors of the backend.
  Everyone on the UA network can see it and nobody can log in or change it.
- **Loki** (HE-1427) keeps the errors of the backend for 7 days (volume `loki-data`), and Grafana shows them.
  It has no log-in and publishes no port. It can use at most 256 MB of memory, because the VM is shared with
  staging.

Nothing is configured by hand: the files are in [`infra/prometheus`](../infra/prometheus),
[`infra/loki`](../infra/loki) and [`infra/grafana`](../infra/grafana), and a deployment applies their changes,
with two exceptions: Loki reads its file only when it starts (`docker compose -p hipereats restart loki` on the
VM), and so does Grafana with its data sources (change the number of the label `pt.ua.hipereats.datasources` in
`docker-compose.prod.yml` in the same pull request, and the deployment creates the container again).

| Alert | SLO | Fires when |
|---|---|---|
| `ReserveSlow` | SLO1 | p95 of reserving a scooter > 500 ms |
| `StartUseSlow` | SLO1 | p95 of starting a use > 500 ms |
| `EndUseSlow` | SLO1 | p95 of ending a use > 500 ms |
| `TelemetryLagHigh` | SLO2 | p95 of the telemetry lag > 5 s |
| `OperatorDashboardSlow` | SLO4 | p95 of the operator dashboard > 1 s |
| `ReportsSlow` | SLO4 | p95 of the reports of the chain manager (`/api/v1/reports/...`, except the page of the technology metrics) > 1 s |
| `FlowServerErrors` | SLO5 to SLO7 | more than 1 % of the requests of one flow fail with 5xx (at least 2) |
| `ApiServerErrors` | SLO5 | the same for the whole API, except the 503 of the page of the technology metrics (it answers them itself while Prometheus is down) |
| `LoginSlow` | SLO6 | p95 of logging in > 1 s |
| `CourierQuerySlow` | SLO7 | p95 of the available scooters or of the shift > 500 ms |
| `BackendDown` | SLO8 | the backend has not answered for 2 minutes |
| `BackendAvailabilityLow` | SLO8 | less than 98 % available in the last 7 days |

Latency, errors and lag are measured over the last 5 minutes. The alerts are only shown on the
dashboard and in Prometheus: no email or message is sent. SLO3 (no double booking) is checked by tests.
The first days after the installation have little history, so a short stop can already fire
`BackendAvailabilityLow`. An outage of the whole VM leaves no data and does not count.

### Runbook: find the cause of a 500 (HE-1427)

Every answer of the API has the ID of its request in the header `X-Request-Id`. An unexpected 500 also has it in
its body, as `requestId`. The errors of the backend have the same ID in Loki.

1. Open the [dashboard](http://deti-tqs-19.ua.pt:3002/d/hipereats-slos). A 500 shows in **Error rate**, and the
   legend says which flow has it. If it is above the limit, `FlowServerErrors` or `ApiServerErrors` is in the list
   of alerts.
2. Drag over the peak in **Error rate** to choose its time range. Every panel follows it. The rate covers the last
   5 minutes, so include the 5 minutes before the peak.
3. Read **Backend errors: the cause of each 500**, at the bottom. Each line starts with the ID of the request and
   says its method and path.
4. The cause is right below: the stack trace starts with it, and the first line with `pt.ua.hipereats` is where it
   happened in our code. The lines of the frameworks are left out (`[45 skipped]`).
5. To follow one request, for example one that a user reported, copy its ID to **Request ID**, at the top.
6. Open a Jira Bug with the ID, the time and the cause, and write first the test that reproduces it.

When the panel has no line for a 500: the backend was down or starting (see **Backend**), or Loki was. The
complete log, with the warnings of the same request and the whole stack trace, is on the VM:
`sudo docker compose -p hipereats logs backend | grep -A 300 <request ID>`.

**What is sent.** Only errors (level `ERROR`), because everyone on the UA network can read the dashboard. Emails
are replaced by `<email>` in the messages and in the stack traces, and so are the values of a row in the errors of
PostgreSQL (`Key (name)=(...)`). The query string of a request is never logged
([`logback-loki.xml`](../backend/src/main/resources/logback-loki.xml)). Other personal data is not recognised: do
not write it in a log message. A client that closes the connection before the end of the answer is not an error,
so it is not sent. Staging, tests and development send nothing: only
`docker-compose.prod.yml` turns on the Spring profile `loki`.

**Alternatives considered.**

| Alternative | Why not |
|---|---|
| New Relic, Datadog or Sentry (cloud) | The logs would leave the university's network, with an account and a key to manage, and the metrics are already in our Grafana. |
| Elasticsearch and Kibana | Elasticsearch alone needs more memory than the VM has free. |
| Grafana Alloy or Promtail, reading the logs of the containers | One more container, with access to the Docker socket. It would be the choice to collect the logs of every container. |
| Tempo (distributed tracing) | There is one backend, so the ID of the request is enough to follow it. |

We chose Loki because it is read by the Grafana we already have, next to the metrics. The backend sends its errors
to it directly ([Loki4j](https://loki4j.github.io/loki-logback-appender/)). The cost is that errors are lost while
Loki is down, and that a backend that stops suddenly may not send its last lines: both stay in the log of the
container.

### Technology metrics page (HE-485)

The chain manager and the admin see the same values in the web UI, on the page *Technology metrics*. The backend
reads them from this Prometheus, at `PROMETHEUS_URL` (`http://prometheus:9090`, set only in
`docker-compose.prod.yml`). Everywhere else the variable is empty, so the page says the metrics cannot be read:

- **Staging** has no Prometheus of its own, and the one of production reads only the production backend. Adding
  staging there would mix its requests into the alerts of production. Check the page on production, or locally
  with the command below.
- **Development** (`docker compose up` or `./mvnw spring-boot:run`): set `PROMETHEUS_URL` to a Prometheus that
  reads your backend, or use the production file as below.

To see it on your machine, add the production file to the usual one, then open
<http://localhost:3002>:

```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up --build
```

## How the VM was set up

Done on 3 Dec 2026, by any team member with `sudo` on the VM. To redo it on a new VM:

1. Docker and Compose from Ubuntu's packages: `sudo apt-get install docker.io docker-compose-v2 docker-buildx`.
2. A local system user for the runner, in the `docker` group, so the runner does not depend on a
   student's UA account:
   `sudo useradd --system --create-home --shell /bin/bash gh-runner && sudo gpasswd -a gh-runner docker`.
3. The production `.env` in `/srv/hipereats/` (folder mode 700, file mode 600, owner `gh-runner`).
4. The runner (Linux x64, checksum checked against the release notes) in `/home/gh-runner/actions-runner`,
   registered as the `gh-runner` user with a token from *Settings → Actions → Runners → New
   self-hosted runner*:

   ```bash
   ./config.sh --unattended --url https://github.com/HiperEats/HiperEats --token <token> \
     --name deti-tqs-19 --labels hipereats-vm
   ```

5. The runner as a systemd service, so it starts again after a reboot:
   `sudo ./svc.sh install gh-runner && sudo ./svc.sh start`.

## Useful commands on the VM

```bash
sudo docker compose -p hipereats ps                 # containers and their health
sudo docker compose -p hipereats logs -f backend    # backend log
sudo ./svc.sh status                                # in /home/gh-runner/actions-runner: the runner
```
