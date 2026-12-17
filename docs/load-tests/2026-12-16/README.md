# SLO2, SLO3 and SLO4 (HE-862), 16 Dec 2026

## Deployment VM, staging stack

The VM has 2 CPUs and 3.7 GiB of RAM, shared by the production and staging stacks. Staging ran `dev` at `e623e20`.
k6 ran on another machine, through the VPN of the University. The telemetry lag was measured by itself, before the k6 run.

| SLO | Target | Result | |
|---|---|---|---|
| SLO2 | p95 of the telemetry lag < 5 s at 10 readings/s | ≤ 0.067 s at 12 readings/s (3600 readings) | [telemetry-lag.md](vm-staging/telemetry-lag.md) |
| SLO3 | 1 of 50 concurrent requests accepted, 49 refused with 409 | 1 accepted, 49 refused | [other-slos.md](vm-staging/other-slos.md) |
| SLO4 | p95 of the dashboard and reports < 1 s with 20 users | dashboard 57 ms, usage report 52 ms | [other-slos.md](vm-staging/other-slos.md) |

**Not measured on the VM:** the technology metrics (`/api/v1/reports/performance`, SLO4). They need Prometheus, which
staging does not have, and production is never a target of a load test (HE-863).

## Development machine

AMD Ryzen 7 7730U, 16 threads, 15 GB of RAM, with k6 on the same machine and both scripts at the same time. The stack
was the one of `docker-compose.prod.yml`, without the web UI and Grafana, built from `dev` at `e623e20`.

| SLO | Result | |
|---|---|---|
| SLO2 | ≤ 0.023 s at 12 readings/s (3480 readings) | [telemetry-lag.md](local/telemetry-lag.md) |
| SLO3 | 1 accepted, 49 refused | [other-slos.md](local/other-slos.md) |
| SLO4 | dashboard 22 ms, usage report 17 ms, technology metrics 38 ms | [other-slos.md](local/other-slos.md) |

Each folder has every metric in `other-slos.json` and the charts in `other-slos.html`. How to repeat it:
[load-tests/README.md](../../../load-tests/README.md).
