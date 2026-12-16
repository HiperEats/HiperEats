# Minutes: I4 checkpoint

**Date:** 11 December 2026
**Next checkpoint:** 18 December 2026 (I5)

## 1. Purpose

Record what we closed in I4 and the decisions about staging, the SLOs and the maintenance ticket list. We reconstructed this record from Jira and GitHub. No formal meeting took place.

## 2. Closing I4

| Deliverable | Status |
|---|---|
| Booking flows | Reservation, start, cancellation and end-of-use flows merged. [Reservation PR #64](https://github.com/HiperEats/HiperEats/pull/64) · [Start-use PR #58](https://github.com/HiperEats/HiperEats/pull/58) · [Cancellation PR #75](https://github.com/HiperEats/HiperEats/pull/75) · [End-use PR #70](https://github.com/HiperEats/HiperEats/pull/70) |
| API documentation and end-to-end testing | OpenAPI documentation and the core Playwright workflow merged. [API docs PR #74](https://github.com/HiperEats/HiperEats/pull/74) · [Playwright PR #71](https://github.com/HiperEats/HiperEats/pull/71) |
| Load tests and observability | The team added k6 load tests, Prometheus alerts and a Grafana dashboard. These changes provide scripts and monitoring for the agreed SLOs. [Load-test PR #77](https://github.com/HiperEats/HiperEats/pull/77) · [Observability PR #78](https://github.com/HiperEats/HiperEats/pull/78) |

**Professor's feedback at the 11 Dec checkpoint:** no feedback or response from the team is recorded in the available sources.

## 3. Decisions made

| # | Topic | Decision |
|---|---|---|
| 1 | Staging | 9 December. Run staging on the same VM as production with its own application stack and database. Both environments use the same Keycloak instance with separate realms. CI deploys passing changes from `dev` to staging. [HE-493](https://hipereats.atlassian.net/browse/HE-493) · [Deployment guide](../deployment.md) |
| 2 | SLO values | 9 December. The Product Owner agreed to p95 under 1 s for login and under 500 ms for available scooters and the courier shift. Start use keeps the specification's p95 target under 500 ms. The server error target is under 1% for each flow and backend availability is at least 98% over seven days. The load test uses 50 concurrent users for five minutes and a separate login scenario at one request per second. [HE-492](https://hipereats.atlassian.net/browse/HE-492) · [SLOs and measurement](../slos.md) |
| 3 | Maintenance ticket list | 11 December. Use one `GET /api/v1/maintenance-tickets` collection endpoint for the operator and technician views. Operators receive all tickets for assignment. Technicians receive unresolved tickets that are unassigned or assigned to them. HE-203 implemented the role-based listing after the checkpoint date. [Decision recorded in HE-871](https://hipereats.atlassian.net/browse/HE-871) · [Implementation PR #87](https://github.com/HiperEats/HiperEats/pull/87) |

## 4. Next steps

- The iteration snapshot was tagged on 12 December. [Iteration 4 snapshot](https://github.com/HiperEats/HiperEats/tree/iter4)
- The maintenance-ticket closure work, including the shared listing, was merged to `dev` on 15 December. [Ticket closure PR #87](https://github.com/HiperEats/HiperEats/pull/87)
