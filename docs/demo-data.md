# Demo data

With Docker Compose (locally and on the deployment server), Flyway runs the scripts of
`backend/src/main/resources/db/demo` after the migrations, at every start of the backend. They only add
what is missing: whatever the users changed in the demo (a scooter sent to maintenance, a deactivated
account) stays as it is after a restart. The tests never load them. All the data is synthetic.

| Script | Story | What it adds |
|---|---|---|
| `afterMigrate__demo_fleet_and_accounts.sql` | HE-477 | stores, scooters and demo accounts |
| `afterMigrate__demo_shifts.sql` | HE-214 | two shifts a day for every courier, for the next 60 days |

Flyway runs them in order of name, so the demo couriers get their shifts at the same start.

## Stores and scooters

The stores and scooter codes are those of the fleet simulator (`simulator/src/main/resources/application.yml`),
so its telemetry reaches scooters the platform knows. Every store has a capacity of 12: its 10 scooters
and room for the operator to register more (BR13).

A demo store is found by its scooters, not by its name: while scooter `XX-01` does not exist, the script
creates a new store for the 10 scooters, even if a store with the same name already exists (store names
are not unique), and it never adds scooters to a store it did not create. Renaming a demo store is kept:
the next start creates no copy of it.

| Store | Scooters | Standard | Long range |
|---|---|---|---|
| Aveiro | `AV-01` to `AV-10` | 01 to 07 | 08 to 10 |
| Ílhavo | `IL-01` to `IL-10` | 01 to 07 | 08 to 10 |
| Águeda | `AG-01` to `AG-10` | 01 to 07 | 08 to 10 |

At the first start, scooter 07 of every store is in maintenance, `AV-10` and `IL-10` are inactive,
`AG-10` is retired, and the others are available. Reserved and in use need a booking, which the demo
data does not create.

## Accounts

| Email | Role | Store |
|---|---|---|
| `operator@demo.hipereats.test` | operator | |
| `manager@demo.hipereats.test` | chain manager | |
| `courier1.aveiro@demo.hipereats.test`, `courier2.aveiro@demo.hipereats.test` | courier | Aveiro |
| `technician.aveiro@demo.hipereats.test` | technician | Aveiro |
| `courier1.ilhavo@demo.hipereats.test`, `courier2.ilhavo@demo.hipereats.test` | courier | Ílhavo |
| `technician.ilhavo@demo.hipereats.test` | technician | Ílhavo |
| `courier1.agueda@demo.hipereats.test`, `courier2.agueda@demo.hipereats.test` | courier | Águeda |
| `technician.agueda@demo.hipereats.test` | technician | Águeda |

The admin is not here: it is the first admin of `FIRST_ADMIN_EMAIL` (HE-35).

**Password.** The script can only write to the platform's database, so it creates the accounts there.
At start-up the backend gives each account ending in `@demo.hipereats.test` its identity in Keycloak,
with the password `DEMO_PASSWORD` from `.env` (at least 8 characters). Admin accounts never get it, even
in that domain. The password is never written in the repository. While `DEMO_PASSWORD` is empty the demo
accounts cannot log in. An identity that already exists keeps its password.

To change `DEMO_PASSWORD`:

- **Locally:** run `docker compose down -v` and start again. This erases all the local data (database
  and Keycloak).
- **On the deployment server: never run `down -v`**, which erases the production database and
  Keycloak. Change the password of each demo user in the Keycloak admin console (realm `hipereats`,
  Users, Credentials), or delete only the demo users there and restart the backend, which creates them
  again with the new `DEMO_PASSWORD`.

On the deployment server, `DEMO_PASSWORD` is set in the server's own `.env`.
