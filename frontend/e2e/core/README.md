# End-to-end tests (HE-476)

Playwright tests of the core use cases against the whole stack of Docker Compose, with the demo
data: nothing is stubbed. They do not run on every build.

| Test                  | Use cases                                                                                                                              |
| --------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| `log-in.spec.js`      | Log in with each role; a wrong password is refused (HE-28)                                                                             |
| `fleet.spec.js`       | The operator registers a scooter and activates it (HE-29, HE-30)                                                                       |
| `courier-use.spec.js` | The courier chooses a delivery order, sees the available scooters, starts a use and ends it at the store (HE-31, HE-32, HE-34, HE-215) |

Reserving a scooter (HE-33) gets its test when HE-33 is in `dev`.

## In CI

The workflow [E2E](../../../.github/workflows/e2e.yml) runs them every day at 12:30 UTC and by hand
(Actions → E2E → Run workflow). It starts the stack with random passwords, runs the tests and keeps
the HTML report as the artifact `e2e-report`.

## Locally

From the repository root, with your `.env` (`DEMO_PASSWORD` and the first admin set):

```sh
docker compose -f docker-compose.yml -f docker-compose.e2e.yml up --build --wait
docker compose -f docker-compose.yml -f docker-compose.e2e.yml exec -T db sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < frontend/e2e/core/shift-now.sql
cd frontend
npx playwright install chromium   # first time only
set -a && . ../.env && set +a && npm run test:e2e
```

- `docker-compose.e2e.yml` makes the simulator ride fast, so the delivery of the use is over in
  seconds and the scooter is back, locked, at its store (BR12), and send an order per store every
  5 s at any time of the day (HE-215).
- `shift-now.sql` gives the demo courier a shift for the whole of today (BR3).
- The tests read `DEMO_PASSWORD`, `FIRST_ADMIN_EMAIL` and `FIRST_ADMIN_PASSWORD` from the
  environment, and open `http://localhost:3000` (`E2E_BASE_URL` changes it).
- The stack keeps its data: run `docker compose down -v` for a clean one. The courier test expects
  the demo courier to have no use in progress.
