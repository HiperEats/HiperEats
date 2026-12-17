# Agent instructions

Instructions for AI assistants and agents working in this repository. Read this file before changing anything. It must stay consistent with `CONTRIBUTING.md` and with the QA Manual in `docs/`; if they disagree, stop and ask a human.

Items marked **(proposal)** are defaults the team has not confirmed yet. Follow them unless a human or a newer decision says otherwise, and never turn a proposal into a hard-coded assumption.

## 1. Project context

HiperEats is the TQS 2026/27 group project (University of Aveiro): a light-mobility **fleet-as-a-service** platform, built to show that quality was engineered in from the start. Quality evidence (tests, CI, quality gates, traceability) matters as much as features.

- **HiperEats owns a fleet of electric scooters** and supplies it as a managed service to a fictional **hypermarket chain** with restaurants and take-away counters.
- **Couriers** are employees of the chain. They take a scooter at their store, deliver meals nearby and return it to the **same store**.
- **HiperEats (operator and technicians)** manages the scooter lifecycle and does maintenance within an SLA.
- **The chain (client)** sets the rules of use (the same for every store), follows usage reports and business KPIs, and pays HiperEats a monthly plan priced by number of scooters and included km. Every km above the allowance is charged per km.
- **Overtime charges are paid by the chain** through Stripe in test mode. There is no deposit per use; a scooter damaged by negligence or missing is charged to the chain at its contract value (BR11). Couriers never pay.
- **Out of scope:** food ordering (orders come from a simulated generator: delivery address and time only), end customers, issuing invoices to the chain, real vehicles and real payments, native mobile apps. The extensions (geofencing and predictive maintenance) stay out until the team decides to do them.

Roles in the system: `COURIER`, `TECHNICIAN`, `OPERATOR`, `CHAIN_MANAGER`, `ADMIN`.

`README.md` has the short version of the concept and the project links. The full specification (personas, user stories, business rules with their IDs, SLOs, architecture) is the Product Specification report in `docs/`. When the code and the specification disagree, raise it in the pull request; do not silently pick one.

The meeting minutes in `docs/Minutes/` record why and when the team decided something. They are dated: a later decision replaces an earlier one. Only what they list as decided is a decision; proposals and open questions are not. When the minutes and the specification disagree, ask a human.

## 2. Repository layout

- `backend/`: Spring Boot, Java 21, Maven, with PostgreSQL 18 as the database (being added in HE-45)
- `frontend/`: web UI in React
- `simulator/`: fleet telemetry simulator and order generator, own container (fleet simulator in HE-50; the order generator is not done yet); talks to the backend only through the telemetry integration interface (MQTT)
- `infra/`: configuration of the other containers: the Mosquitto broker, the Keycloak realm (`infra/keycloak/hipereats-realm.json`, HE-195), Prometheus with the alerts on the SLOs and the Grafana dashboard (`infra/prometheus`, `infra/grafana`, HE-478), and Loki with the errors of the backend (`infra/loki`, HE-1427)
- `load-tests/`: k6 load test of the critical flows and its data (`load-tests/README.md`)
- `docs/`: reports in PDF (Product Specification, QA Manual), architecture diagrams and the meeting minutes (`docs/Minutes/`)
- `.github/`: CI workflows, pull request template, Dependabot

## 3. Architecture rules (backend)

Ports and adapters (hexagonal). Package layout **(proposal)**:

```
pt.ua.hipereats/
  domain/            entities, value objects, business rules; no Spring, JPA or HTTP imports
  application/       use cases; ports as interfaces (port/in, port/out)
  adapters/in/web/       REST controllers and request/response DTOs
  adapters/out/persistence/  JPA entities and repositories
  adapters/out/telemetry/    MQTT subscriber, telemetry message mapping
  adapters/out/payments/     Stripe client
  adapters/out/identity/     Keycloak client (log-in and Admin API)
```

- Business rules live in `domain/` and `application/`, never in controllers, DTOs or adapters.
- Controllers are thin: validate input, call a use case, map the result. Never expose JPA entities in the API.
- The fleet simulator and Stripe are reached **only** through their port interfaces. A different simulator, or a fake Stripe in tests, must be pluggable with no change to business logic. Never call the Stripe SDK outside `adapters/out/payments`.
- **Authentication and authorization (HE-195):** Keycloak checks who the user is (password, access tokens); the backend decides what the user can do. Keycloak is reached only through the `IdentityProvider` port (`adapters/out/identity`). The backend accepts only tokens signed by the realm `hipereats` for its client `hipereats-backend`, finds the account by the token's `email`, and takes the role and the active status from its own `user_accounts` table. Never read roles from Keycloak, never store passwords in the backend, and never sign tokens in the backend. The token must also have `email_verified` true; when it has no `email`, the account is found by `preferred_username` (in the realm, the username is the email). Trusting the email is safe only because users cannot edit their own email or username in the realm (only admins can): never allow it, or a user could take over another platform account by changing their email.
- Two couriers may book the same scooter at once: bookings must be transactional and safe under concurrency (one wins, the other gets a clear error).

## 4. Domain rules

- **Scooter states:** `INACTIVE`, `AVAILABLE`, `RESERVED`, `IN_USE`, `MAINTENANCE`, `RETIRED`. A new scooter starts `INACTIVE` when the operator registers it at a store (BR13). Allowed transitions (Product Specification, 3.3):
  - inactive to available: operator activates the scooter
  - available to reserved: courier reserves the scooter (BR1 to BR4)
  - available to in use: courier starts a use immediately and the platform unlocks the scooter (BR1 to BR4, BR12)
  - reserved to in use: use starts and the platform unlocks the scooter (BR5, BR12)
  - reserved to available: reservation cancelled or expired (BR5)
  - in use to available: scooter locked at its own store and use ended (BR6, BR7, BR12)
  - in use to maintenance: use ended with low battery, with a fault, or with a problem reported by the courier (BR8)
  - available to maintenance: fault reported by telemetry, or sent by the operator (BR8, BR9)
  - maintenance to available: ticket closed by the technician (BR11)
  - maintenance to inactive: ticket closed with the scooter missing; the operator later reactivates it, if found, or retires it (BR11, HE-205)
  - available or maintenance to inactive: operator deactivates the scooter
  - inactive to retired: operator retires the scooter; `RETIRED` is final

  Any other transition is an error. A fault reported while the scooter is in use is recorded and handled when the use ends.
- **Business rules** have IDs (`BR<n>`) in the Product Specification. Refer to them by ID in code comments only where it helps, and always in the tests: `@DisplayName` in JUnit, tags in Gherkin.
- **Rule parameters are configuration, not constants.** The chain manager changes only the reservation validity (BR5) and the low-battery alert level (BR8), for all stores at once. Every other value is fixed and comes from application configuration: range margin, delivery radius, maximum use duration, grace period, overtime fee, peak windows, SLA times, plan km and price per extra km. Take the values from the Product Specification; never guess them.
- **Time:** inject a `java.time.Clock`; never call `now()` directly in domain or application code. Boundary tests depend on it. Time zone `Europe/Lisbon`.
- **Money:** `BigDecimal`, never `double`.
- **Database schema:** PostgreSQL 18, created only by Flyway migrations in `backend/src/main/resources/db/migration`. Hibernate validates the entities against the schema (`ddl-auto=validate`) and never changes it. Each story adds the tables it needs in a **new** migration; a migration already merged into `dev` is never edited. Name new migrations with a timestamp so that parallel branches do not collide: `V<yyyyMMddHHmm>__<what_it_does>.sql`, for example `V202611241030__create_stores_and_scooters.sql`. A branch merged later can bring a migration older than the last one applied, so Flyway runs with `spring.flyway.out-of-order=true`: it applies the missing one instead of refusing to start.
- **Integration tests that start the whole application** are annotated with `@IntegrationTest` (in `backend/src/test/java/pt/ua/hipereats`): the backend on a random port, a `RestTestClient`, a real PostgreSQL 18 and a real Keycloak with the realm of `infra/keycloak` in Testcontainers, and `TestAccounts` to create accounts (on the platform and in Keycloak) and get real tokens. Every `*IT` and the Cucumber configuration use it, so `./mvnw verify` starts one application context, one PostgreSQL and one Keycloak. Do not add another `@SpringBootTest` configuration, and never use an embedded database (H2).
- **Do not invent business rules.** If a story needs a rule the specification does not define, ask, or state the assumption in the pull request.

## 5. REST API conventions

- Resources, not actions, all under `/api/v1`: `/stores`, `/scooters`, `/bookings`, `/maintenance-tickets`, `/charges`, `/rules`, `/reports/usage`, `/reports/performance`, `/users`. Ending a use is an update of the booking, not a separate action endpoint. A reservation (HE-33) is a booking with status `RESERVED`, created at the sub-resource `POST /bookings/reservations`; starting a use, also from a reservation, is `POST /bookings`.
- Plural nouns, `camelCase` JSON fields, ISO-8601 timestamps with offset.
- Status codes **(proposal)**: `201` with `Location` on creation, `400` invalid input, `401` not authenticated, `403` wrong role, `404` not found, `409` state conflict (scooter already taken), `422` business rule violated. Error bodies use Spring's `ProblemDetail`, naming the rule when one applies (for example `BR1`).
- Role checks happen in the backend on every endpoint, not only in the UI.
- Document every endpoint for OpenAPI and Swagger UI (springdoc, HE-381, HE-495), next to the endpoint: `@Operation(summary = ..., description = ...)`, where the description says what the endpoint does and why, naming its story (`HE-<n>`) and the business rules it applies; one `@ApiResponse` per status code it can answer, with its cause; `@Parameter(description = ...)` on every path and query parameter; and `@Schema(description = ...)` on every field of a request body, with its allowed values. `OpenApiConfiguration` adds the `401` of protected endpoints and the `ProblemDetail` body of errors. An endpoint open without a token also has `@SecurityRequirements`. `OpenApiIT` fails when an endpoint of `/api/v1` is missing, or when its summary, its description with the story, a parameter, a body field or the cause of a status code is not documented. Swagger UI is at `/swagger-ui.html`.

## 6. Telemetry contract (proposal)

- MQTT topic per scooter: `hipereats/scooters/{scooterCode}/telemetry`.
- JSON message: `scooterCode`, `timestamp`, `batteryPercent`, `latitude`, `longitude`, `locked`, `fault` (null when none).
- `timestamp` is ISO-8601 with offset and 3 decimals (milliseconds); `batteryPercent` is an integer from 0 to 100.
- Unlock command of BR12, backend to simulator: topic `hipereats/scooters/{scooterCode}/commands`, QoS 1, message `commandId`, `type` (`UNLOCK`), `sentAt`. `commandId` is required and identifies the command per scooter.
- Delivery orders of the order generator (HE-215), simulator to backend: topic `hipereats/orders`, QoS 1, message `orderId`, `storeCode` (the prefix of the store's scooter codes), `deliveryAddress`, `latitude`, `longitude`, `createdAt`. The backend computes the delivery distance from the store's location; reserving and starting a use take the `orderId`, never a distance.
- Acknowledgement, simulator to backend: topic `hipereats/scooters/{scooterCode}/acks`, QoS 1, message `commandId`, `scooterCode`, `type`, `acknowledgedAt`. A command without id, for an unknown scooter, of an unknown type or for a parked scooter that reports 0 % gets no acknowledgement. When no acknowledgement arrives, the backend resends the command with the **same** `commandId`; the simulator acknowledges it again without starting a second trip.
- `simulator/README.md` has the full contract with examples.
- The simulator and order generator values (Product Specification, 4.3) are configurable through environment variables, so that load tests can raise the rate.
- The contract is documented and tested on both sides, so another simulator can replace ours.

## 7. Testing rules

- **Every change comes with tests.** Business rules get unit tests that cover their boundary values (for example, for BR1 and a delivery at 3 km: a range of 7.2 km accepted, 7.1 km refused).
- **Test first (TDD) is a team rule, mandatory at least for the business rules (BR).** Write the test, see it fail for the expected reason, then write the code. The failing tests are committed before the code, in a separate commit.
- **Unit tests** are named `*Test` and run with Surefire; **integration tests** are named `*IT` and run with Failsafe, separately **(proposal)**.
- **Integration tests** cover persistence, the adapters (telemetry, payments) and the REST API. They use Testcontainers for the database (PostgreSQL 18, the same engine as production), the MQTT broker (Mosquitto) and Keycloak (the same image and realm as Docker Compose). Tests never call the real Stripe API in CI; use a simulated Stripe.
- **Acceptance tests:** Gherkin features with Cucumber, tagged with the rule they cover (`@BR1`) and the story key (`@HE-12`).
- **Traceability:** link JUnit tests to their Jira story with `@Requirement("HE-12")` from `xray-junit-extensions`; Gherkin scenarios are linked by the story tag of their feature (`@HE-12`). The key must be an existing Story or Epic, never a task. CI imports the results of `dev` into Xray.
- **End-to-end tests** (Playwright, `frontend/e2e/core`) do not run on every build: the workflow `E2E` runs them daily and by hand against the whole stack. Load tests (k6, `load-tests/`, HE-475) check the SLO thresholds of `docs/slos.md` against a running stack: by hand, and in the workflow `Load test` after each staging deployment (HE-863). Never against production.
- Test names follow `whenX_thenY`: `whenBatteryBelowRequiredRange_thenBookingIsRefused`. They state the situation and the observable result, not the method called.
- Tests of a business rule also have a `@DisplayName` that starts with the rule ID: `@DisplayName("BR1: booking refused below the required range")`.
- Each test follows Arrange, Act, Assert and checks one behaviour. Use AssertJ for assertions; mock only ports, not domain classes.
- **Never weaken, skip or delete existing tests, or loosen quality gate settings, to make a build pass.**

## 8. Frontend

- React with Vite (JavaScript, JSX). Format with Prettier (`.prettierrc.json`) and lint with oxlint (`.oxlintrc.json`); unit tests with Vitest and React Testing Library, next to the component (`App.test.jsx`).
- In development, Vite forwards `/api` to the backend on `localhost:8080`; in Docker, nginx does the same. Always call the API with relative paths (`/api/v1/...`).
- One web UI with views per role; the backend is the source of truth for permissions.
- Use semantic HTML and labelled form fields (accessibility checks are a valued practice). Add `data-testid` attributes where Playwright needs stable selectors. Every page of a role is checked by axe in `e2e/accessibility/accessibility.spec.js` (HE-479): a new page gets its test there, with the API answered by `e2e/accessibility/api.js`. A main page of a role also gets a screenshot in `e2e/visual/pages.spec.js` (HE-1428).

## 9. Security and data

- Never write secrets, credentials or real personal data in code, tests, fixtures or commits. Use synthetic data only.
- Stripe test keys, the Keycloak client secret and admin password, and other secrets come from environment variables, set from GitHub Secrets in CI. The realm file reads the client secret from `KEYCLOAK_CLIENT_SECRET`; never write it in the file. `.env` files are not committed (see `.gitignore`).

## 10. Git and pull requests

- Follow `CONTRIBUTING.md` for code style, branch names and commit messages: branch `HE-<n>-short-description`, commits and the pull request title starting with the story key. CI fails a pull request whose title does not start with `HE-<n>` (job `Pull request title (story key)`).
- Work on a feature branch created from `dev` and propose every change as a pull request to `dev`: one story per pull request, small changes. Only `dev` goes to `main`, also through a pull request.
- Never push to `dev` or `main` and never merge. A human reviews and approves every pull request.
- Fill in the pull request template, including the **AI use** section: what was produced by an agent, and which AI review findings were accepted or rejected.

## 11. Definition of ready and definition of done

- Before you start a story or task, check what you can see of the definition of ready in `CONTRIBUTING.md` (story format, acceptance criteria, BR IDs, Gherkin scenarios) and ask the human to confirm the parts that are in Jira (story points, "is blocked by" links, review by the Product Owner). If something is missing, do not start: tell the human what is missing.
- See the definition of done in `CONTRIBUTING.md`.
- A story with a user-facing flow is done only when its page in `frontend/` works against the real API and has component tests (see section 8), in the same pull request as the backend. The backend alone does not finish the story.

## 12. Build and test commands

Backend (in `backend/`, Java 21):

- `./mvnw test`: unit tests (`*Test`, Surefire)
- `./mvnw clean verify`: unit and integration tests (`*IT`, Failsafe), packaging and the JaCoCo coverage report of all the tests (`target/site/jacoco/`)
- `./mvnw spring-boot:run`: run on `localhost:8080`
- `./mvnw spotless:apply`: format the Java code (Palantir Java Format); CI runs `./mvnw spotless:check`

Simulator (in `simulator/`, Java 21):

- `./mvnw test`: unit tests (`*Test`, Surefire)
- `./mvnw clean verify`: unit and integration tests (`*IT`, Failsafe, needs Docker), packaging and the JaCoCo coverage report of all the tests (`target/site/jacoco/`)
- `./mvnw spotless:apply`: format the Java code; CI runs `./mvnw spotless:check`

Frontend (in `frontend/`, Node 22):

- `npm ci`: install dependencies
- `npm test`: unit tests (Vitest)
- `npm run coverage`: unit tests with coverage (`coverage/lcov.info`, read by SonarCloud; CI runs this instead of `npm test`)
- `npm run format`: format the code (Prettier); CI runs `npm run format:check`
- `npm run lint`: lint (oxlint)
- `npm run test:a11y`: accessibility checks with Playwright and axe (`e2e/accessibility/`, WCAG 2.1 AA, fails on serious or critical violations; first time: `npx playwright install chromium`)
- `npm run lighthouse`: Lighthouse CI on the log-in page and the home page of each role, after `npm run build` (`lighthouserc.cjs`, HE-1426): performance and best practices, minimum score 0.9; reports in `lighthouse-report/`. A change of a role's home page (`HOME` in `src/roles.js`) changes its address there
- `npm run test:visual`: visual regression tests with Playwright (`e2e/visual/`, HE-1428): screenshots of the main pages compared with their references; after an intended change of the look, `npm run test:visual -- --update-snapshots` and commit the new references
- `npm run test:e2e`: end-to-end tests of the core use cases (`e2e/core/`, HE-476) against a running Docker Compose stack with `docker-compose.e2e.yml`; not on every build (workflow `E2E`, daily and by hand). How to run them: `e2e/core/README.md`
- `npm run dev`: development server on `localhost:5173`
- `npm run build`: production build into `dist/`

Whole stack (repository root):

- First time only: `cp .env.example .env` and set your own `POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_CLIENT_SECRET` (at least 32 characters) and the first admin (`FIRST_ADMIN_EMAIL`, `FIRST_ADMIN_PASSWORD`: at least 8 characters, not the email) in `.env` (never committed). Every `docker compose` command needs it, even for a service that does not use the database, so that the database never starts without a password.
- `docker compose up --build`: web UI on `localhost:3000`, backend on `localhost:8080`, PostgreSQL on `localhost:5432`, Keycloak admin console on `localhost:8081`, MQTT broker on `localhost:1883`
- `docker compose down`: stop it (the data stays in the `db-data` and `keycloak-data` volumes; `docker compose down -v` erases them)

Backend alone with `./mvnw spring-boot:run` needs a database and Keycloak: start them with `docker compose up -d db keycloak` and pass the values of `.env` as `DB_URL`, `DB_USER`, `DB_PASSWORD` and `KEYCLOAK_CLIENT_SECRET` (the command is in `CONTRIBUTING.md`). The password is stored in the `db-data` volume the first time the database starts: after changing `POSTGRES_PASSWORD` (or `POSTGRES_USER`, `POSTGRES_DB`), run `docker compose down -v`, which erases the local data. Integration tests (`./mvnw verify`) need Docker running, because Testcontainers starts PostgreSQL and Keycloak.

Format the code and run the tests of every part you changed before opening a pull request. CI fails on code that is not formatted.

## TDD workflow

Test first (TDD) is mandatory at least for the business rules (BR), as `CONTRIBUTING.md` says; use it for the rest of the code whenever you can. Work in Red → Green → Refactor cycles. Each agent has one role per task; do not take on another role unless explicitly told to.

### Roles

**Test Writer (Red)**
- Input: the spec / user story only. Do not read or rely on existing implementation code for the feature under test.
- Write the smallest set of tests that captures ONE behaviour.
- Run the tests and confirm they fail for the right reason (assertion failure, not compile/import errors).
- Commit the failing tests on their own, before any code, with the story key: `HE-<n> Add failing tests for <behaviour>`.

**Implementer (Green)**
- Input: the failing tests.
- NEVER modify, delete, skip or weaken tests (no `@Disabled`, `skip`, changed assertions). If a test seems wrong, stop and report it instead of changing it.
- Write the minimum code needed to make the tests pass.
- Run the full test suite; all tests must pass before finishing.
- Commit the code in a separate commit after the tests: `HE-<n> <description>`. Only the last commit of the pull request has to pass CI.

**Refactor**
- Improve structure without changing behaviour. Tests must stay green and untouched.
- Commit with the story key: `HE-<n> <description>`.

**Reviewer**
- Review with fresh eyes; do not assume previous agents were correct.
- Check two things:
  1. Code quality: readability, design, edge cases, error handling.
  2. Test quality: do the tests actually cover the spec? Missing cases? Tests that pass trivially?
- Report findings as a list; do not fix code yourself unless asked.

### Rules for all agents
- Work in small cycles: one behaviour at a time, never a whole feature at once.
- Always run tests yourself and base conclusions on the real output. Never claim "should pass".
- Test command: `./mvnw test` in `backend/` or `simulator/` (`./mvnw verify` for integration tests, needs Docker); `npm test` in `frontend/`.
- Mutation testing: `./mvnw org.pitest:pitest-maven:mutationCoverage` in `backend/` (report in `backend/target/pit-reports/`) — run before review when available. The simulator has no PIT yet.
- Tests live in `backend/src/test/java` and `simulator/src/test/java`, implementation in `backend/src/main/java` and `simulator/src/main/java`; frontend tests sit next to the code as `*.test.js(x)` in `frontend/src/`.
- If requirements are ambiguous, ask instead of guessing.
