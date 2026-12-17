# k6 test of SLO3 and SLO4 (HE-862)

2026-12-17T17:23:50.227Z, http://deti-tqs-19.ua.pt:8082

## SLO3: 50 concurrent requests for the same scooter

| Accepted (201) | SLO | Refused (409) | SLO | Result |
|---|---|---|---|---|
| 1 | 1 | 49 | 49 | pass |

## SLO4: dashboard and reports, 20 concurrent users, 300 s

| Page | Requests | p95 | SLO | Expected answers | Result |
|---|---|---|---|---|---|
| operator_dashboard | 5552 | 56 ms | < 1000 ms | 100.00 % | pass |
| usage_report | 5552 | 51 ms | < 1000 ms | 100.00 % | pass |
| performance_report | - | - | < 1000 ms | - | not measured |
