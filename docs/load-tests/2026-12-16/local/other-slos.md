# k6 test of SLO3 and SLO4 (HE-862)

2026-12-16T19:10:07.772Z, http://localhost:8080

## SLO3: 50 concurrent requests for the same scooter

| Accepted (201) | SLO | Refused (409) | SLO | Result |
|---|---|---|---|---|
| 1 | 1 | 49 | 49 | pass |

## SLO4: dashboard and reports, 20 concurrent users, 300 s

| Page | Requests | p95 | SLO | Expected answers | Result |
|---|---|---|---|---|---|
| operator_dashboard | 5789 | 22 ms | < 1000 ms | 100.00 % | pass |
| usage_report | 5789 | 17 ms | < 1000 ms | 100.00 % | pass |
| performance_report | 5789 | 38 ms | < 1000 ms | 100.00 % | pass |
