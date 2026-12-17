# SLO2, SLO3 and SLO4 (HE-862), 17 Dec 2026

Deployment VM, staging stack, running `dev` at `fe014f9`: the run of [16 Dec](../2026-12-16/README.md) repeated with the
delivery orders (HE-215), which every use now needs. The VM has 2 CPUs and 3.7 GiB of RAM, shared by the production and
staging stacks. k6 ran on another machine, through the VPN of the University. The telemetry lag was measured by itself,
before the k6 run.

| SLO | Target | Result | 16 Dec | |
|---|---|---|---|---|
| SLO2 | p95 of the telemetry lag < 5 s at 10 readings/s | ≤ 0.023 s at 12 readings/s (3600 readings) | ≤ 0.067 s | [telemetry-lag.md](vm-staging/telemetry-lag.md) |
| SLO3 | 1 of 50 concurrent requests accepted, 49 refused with 409 | 1 accepted, 49 refused | the same | [other-slos.md](vm-staging/other-slos.md) |
| SLO4 | p95 of the dashboard and reports < 1 s with 20 users | dashboard 56 ms, usage report 51 ms | 57 ms, 52 ms | [other-slos.md](vm-staging/other-slos.md) |

**Not measured on the VM:** the technology metrics (`/api/v1/reports/performance`, SLO4). They need Prometheus, which
staging does not have, and production is never a target of a load test (HE-863). They were measured on a development
machine on 16 Dec.

Every metric is in `other-slos.json` and the charts in `other-slos.html`. How to repeat it:
[load-tests/README.md](../../../load-tests/README.md).
