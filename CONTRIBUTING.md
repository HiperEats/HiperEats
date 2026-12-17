# Contributing to HiperEats

Guidelines for every contributor, human or agent: how to run the project, how a story reaches `dev` and then `main`, and what we expect from the code. Keep this file consistent with `AGENTS.md` and with the QA Manual, which will explain the rationale (first version planned for Iteration 2, HE-42).

## Where things are

| What | Where |
|---|---|
| Product concept, team and project links | [README.md](README.md) |
| User stories, sprint and their state | [Jira backlog](https://hipereats.atlassian.net/jira/software/projects/HE/boards/2/backlog) |
| User stories, business rules (`BR<n>`), lifecycles, SLOs and API | [Product Specification](docs/HiperEats%20-%20Product%20Specification%20report.pdf) |
| SLOs of the critical flows: the targets of the specification, those it does not have yet, and how they are measured | [docs/slos.md](docs/slos.md) |
| Team decisions, by meeting | [Meeting minutes](docs/Minutes); a later decision replaces an earlier one |
| Package layout, domain, REST, telemetry and testing rules | [AGENTS.md](AGENTS.md); they apply to humans too |
| Gherkin scenarios | [backend/src/test/resources/features](backend/src/test/resources/features) |
| CI pipeline | [.github/workflows/ci.yml](.github/workflows/ci.yml) |

`backend/` is the Spring Boot platform, `frontend/` the React web UI, `simulator/` the fleet simulator (MQTT contract in `simulator/README.md`) and `infra/` the configuration of the other containers.

## Set up the project

You need Git, **Java 21**, **Node 22** (22.22.2 or newer, with npm) and **Docker** with Compose. Maven comes with the repository (`./mvnw`; on Windows, `mvnw.cmd`).

```bash
git clone https://github.com/HiperEats/HiperEats.git
cd HiperEats
cp .env.example .env      # once; then set your own passwords, KEYCLOAK_CLIENT_SECRET and the first admin in .env
docker compose up --build
```

`.env` holds the database credentials, the Keycloak admin password, the secret of the backend's Keycloak client and the first admin (`FIRST_ADMIN_EMAIL`, `FIRST_ADMIN_PASSWORD`, HE-35), and is never committed. Every `docker compose` command needs it. On a new installation the backend creates that admin at start-up, when the platform has no admin yet: log in with it and create the other accounts.

Open <http://localhost:3000>: the page shows the status of the backend. The backend answers on <http://localhost:8080/api/status> and documents its API in Swagger UI at <http://localhost:8080/swagger-ui.html>, PostgreSQL listens on `localhost:5432` (this machine only), the Keycloak admin console on <http://localhost:8081> (this machine only; user `admin`, password `KEYCLOAK_ADMIN_PASSWORD`) and the MQTT broker on port 1883. Stop everything with `docker compose down`; the data stays in the `db-data` and `keycloak-data` volumes, and `docker compose down -v` erases it.

**Demo shifts (HE-214).** With Docker Compose (here and on the deployment server), Flyway also runs `backend/src/main/resources/db/demo` at every start of the backend: every courier account gets two shifts a day, 11:00–15:00 and 18:00–22:00 (Europe/Lisbon), for the next 60 days, without touching the shifts it already has. A courier created while the backend runs gets them at the next start (`docker compose restart backend`). The tests never load them.

**Demo fleet and accounts (HE-477).** `db/demo` also creates the three stores of the fleet simulator (Aveiro, Ílhavo, Águeda) with their 10 scooters each, and demo accounts of every role but admin, ending in `@demo.hipereats.test`. They log in with `DEMO_PASSWORD` from `.env`. It only adds what is missing, so the changes made in the demo stay after a restart. The list is in [docs/demo-data.md](docs/demo-data.md).

Keycloak (HE-195) checks who the user is: it keeps the passwords and signs the access tokens. The backend still decides what each user can do, from the role and status of the account in its own database. A user needs both: an identity in Keycloak and an account in the backend with the same email.

To work on one part without rebuilding the containers, run the backend and the frontend in separate terminals. Start only the database and Keycloak in Docker; the backend container must be stopped, because both use port 8080:

| Directory | Command | Result |
|---|---|---|
| repository root | `docker compose up -d db keycloak` | PostgreSQL on `localhost:5432`, Keycloak on `localhost:8081` |
| `backend/` | `set -a; . ../.env; set +a; DB_URL=jdbc:postgresql://localhost:5432/$POSTGRES_DB DB_USER=$POSTGRES_USER DB_PASSWORD=$POSTGRES_PASSWORD ./mvnw spring-boot:run` | backend on `localhost:8080`, using the database and the Keycloak client secret of `.env` (Keycloak at its default address, `http://localhost:8081`) |
| `frontend/` | `npm ci`, then `npm run dev` | web UI on `localhost:5173`, which forwards `/api` to the backend |

### Common problems

| What you see | Cause and fix |
|---|---|
| `address already in use` (Docker) or `Port 8080 was already in use` (backend) | Another program uses the port. Run `docker compose down`, or stop the program that uses 8080, 8081, 3000, 5432 or 1883. |
| `Cannot connect to the Docker daemon` | Docker is not running. Start it and try again. |
| `required variable POSTGRES_PASSWORD is missing a value` | There is no `.env`. Run `cp .env.example .env` and set a password. |
| `required variable KEYCLOAK_CLIENT_SECRET is missing a value`, or the backend stops with `Set KEYCLOAK_CLIENT_SECRET` | `.env` has no `KEYCLOAK_CLIENT_SECRET`, or it is shorter than 32 characters (an old `.env` may still have `JWT_SECRET`, which is no longer used). Add one, for example the output of `openssl rand -base64 48`, and `KEYCLOAK_ADMIN_PASSWORD`. |
| Logging in answers 503 "Logging in is not available right now" | The backend cannot reach Keycloak, or Keycloak refuses its client secret. Check that `keycloak` is running (`docker compose ps`). Keycloak reads the secret only the first time it imports the realm: after changing `KEYCLOAK_CLIENT_SECRET`, run `docker compose down -v` (erases the local data) and start again. |
| A change to `infra/keycloak/hipereats-realm.json` (for example the password policy) has no effect | Keycloak imports the realm only when it does not exist yet, so an existing `keycloak-data` volume keeps the old realm. Run `docker compose down -v` (erases the local data) and start again. |
| `password authentication failed for user` | The password in `.env` changed after the database was created. Run `docker compose down -v` (erases the local data) and start again. |
| Integration tests fail with `Could not find a valid Docker environment` | Testcontainers needs Docker running for `./mvnw verify` (it starts PostgreSQL and Keycloak). |
| `release version 21 not supported` | Maven runs with an older Java. Check it with `./mvnw -version` and point `JAVA_HOME` to Java 21. |
| `EBADENGINE` warnings in `npm ci` | Node is too old or an unsupported version. Check it with `node --version`. |

## Run the tests

Format the code and run the tests of every part you changed before opening a pull request. CI runs `./mvnw spotless:check` and `./mvnw verify` (backend and simulator) and all the frontend commands, with `npm run format:check` in place of `npm run format` and `npm run coverage` in place of `npm test`.

| Directory | Command | What it runs |
|---|---|---|
| `backend/` | `./mvnw test` | unit tests (`*Test`) |
| `backend/` | `./mvnw clean verify` | unit, integration (`*IT`) and Cucumber acceptance tests, and the coverage report of all of them |
| `backend/` | `./mvnw test -Dtest=StatusControllerTest` | one unit test class |
| `backend/` | `./mvnw spotless:apply` | formats the Java code (`spotless:check` only checks it, as CI does) |
| `simulator/` | `./mvnw test` | unit tests (`*Test`) |
| `simulator/` | `./mvnw clean verify` | unit and integration (`*IT`) tests, with Mosquitto in Docker, and the coverage report of all of them |
| `simulator/` | `./mvnw spotless:apply` | formats the Java code (`spotless:check` only checks it, as CI does) |
| `frontend/` | `npm ci` | installs the dependencies, needed before the commands below |
| `frontend/` | `npm run lint` | lint (oxlint) |
| `frontend/` | `npm run format` | formats the code with Prettier (`npm run format:check` only checks it, as CI does) |
| `frontend/` | `npm test` | unit tests (Vitest) |
| `frontend/` | `npm run coverage` | unit tests with coverage, the report SonarCloud reads (`coverage/lcov.info`) |
| `frontend/` | `npm run test:a11y` | accessibility checks: axe on every page in Chromium, WCAG 2.1 AA, fails on serious violations (HE-479; once: `npx playwright install chromium`) |
| `frontend/` | `npm run lighthouse` | Lighthouse CI: performance and best practices of the log-in page and the home page of each role, minimum score 0.9, about 4 minutes (HE-1426; run `npm run build` first; once: `npx playwright install chromium`); reports in `frontend/lighthouse-report/` |
| `frontend/` | `npm run test:visual` | visual regression: a screenshot of each main page of every role, compared with its reference in `e2e/visual/` (HE-1428). After an intended change of the look, update the references in the same pull request: `npm run test:visual -- --update-snapshots` |
| `frontend/` | `npm run test:e2e` | end-to-end tests of the core use cases against the running stack (HE-476; how: `frontend/e2e/core/README.md`); CI runs them daily, not on every build |
| `frontend/` | `npm run build` | production build |

If you changed only documentation (Markdown files or images), you do not need to set up the project or run the tests: check the links and how the page looks on GitHub. The branch, the pull request and the approval are the same, and CI still runs.

Reports: `backend/target/surefire-reports/` (unit), `backend/target/failsafe-reports/` (integration), `backend/target/cucumber/cucumber.html` (acceptance), `backend/target/site/jacoco/index.html` (coverage) and `backend/target/xray/` (the reports for Xray). The simulator writes the same reports under `simulator/target/`. Without `clean`, the coverage of earlier runs is added to the report. The frontend coverage is printed in the terminal and written to `frontend/coverage/lcov.info`.

## Work process

The short version of how the team works; the QA Manual (HE-42) will have the full one, and the two must agree.

### Iterations

- Five one-week iterations, from Friday to Friday. Each one starts at the checkpoint in the practical class (P4, Fridays), where we show the outcomes of the one that ends.
- **Kick-off meeting**, on the checkpoint day: we record the professor's feedback, plan the iteration (sprint planning) and create its sprint in Jira with the stories and tasks we commit to. Each member takes stories and tasks of their own.
- **Grooming:** the Product Owner writes and refines the stories of the next iteration; the team reviews them, estimates their story points and checks the definition of ready before they enter a sprint.
- **Team meetings:** one or two a week. The minutes are in [docs/Minutes](docs/Minutes), one file per meeting (`minutes-YYYY-MM-DD[-<topic>].md`, the topic is optional), with the decisions, who does what, and the open questions.
- **End of the iteration:** everything for the checkpoint is merged into `dev`, `dev` goes to `main` through a pull request **(proposal)**, the reports are exported as PDF to `docs/`, and `main` is tagged `iter<n>` (`iter1`, `iter2`, ...). The final presentation (18 Dec) is tagged `v1.0`. The burndown and velocity charts of the sprint are in Jira (Reports).

### From the backlog to done

1. Grooming: the story meets the [definition of ready](#definition-of-ready) and enters the sprint at sprint planning. Jira: **To Do**.
2. A member takes it, creates its branch and writes the tests first, at least for the business rules (see [Workflow](#workflow) and [Tests](#tests)). Jira: **In Progress**.
3. Pull request to `dev`, with the template filled in. CI runs the build, the tests and the SonarCloud quality gate; Claude reviews it, and another member reviews it (see [Reviews](#reviews)). Jira: **In Review**.
4. Approval, every conversation resolved and the required checks green; the author merges (see [Merge rules](#merge-rules)). On `dev`, CI imports the test results into Xray, where the story shows its coverage (HE-41).
5. The story meets the [definition of done](#definition-of-done) and the Product Owner accepts it. Jira: **Done**.

### Roles

Everyone develops: implements and tests stories, with their own pull requests and commits. On top of that, each member holds one or more roles (who holds each one is in the [README](README.md#project-team)):

| Role | Does |
|---|---|
| Team Coordinator | Distributes the tasks fairly and checks that the team follows the plan; acts early on problems; makes sure the outcomes are delivered on time |
| Product Owner | Represents the client and knows the domain; writes and refines the stories and the Product Specification; clarifies features for the team; accepts the story increments |
| QA Engineer | Promotes the QA practices with the other roles; makes sure the tools that measure quality are in place (quality gate, Xray, dependency scanning, AI review); checks that the team follows the agreed practices, including the AI rules |
| DevOps Master | Makes sure the development and production infrastructure is in place: repository and its rules, CI/CD pipelines, containers, deployment environment, databases |

A role answers for an area; the tasks themselves are distributed among everyone at the kick-off meeting. For example, the quality gate (HE-40) is Daniel's (decision 5 of the [minutes of 20 Nov](docs/Minutes/minutes-2026-11-20-i2-kickoff.md)).

## Workflow

We follow GitHub flow with an integration branch, `dev`. Every change reaches `dev` through a pull request, and `main` receives changes only through a pull request from `dev`. Both branches are protected, and `main` is always deployable.

`dev` goes to `main` at the end of each iteration, with CI passing **(proposal)**.

1. Pick a story or task from the current sprint in Jira that meets the [definition of ready](#definition-of-ready) (see [Stories](#stories)) and move it to **In Progress**.
2. Create a branch from an up-to-date `dev`, named after the story key: `HE-<n>-short-description` (for example `HE-12-booking-endpoint`).

   ```bash
   git fetch origin
   git switch --no-track -c HE-12-booking-endpoint origin/dev
   ```

3. Write the tests first, see them fail and commit them; then write the code and commit it separately. This is mandatory at least for the business rules (see [Tests](#tests)).
4. Start every commit message with the story key: `HE-12 add booking endpoint`.
5. Before you push, run the checks that CI runs for the parts you changed. `./mvnw verify` does not check the formatting, so run both:
   - backend and simulator: `./mvnw spotless:check`, then `./mvnw verify`;
   - frontend: `npm run format:check`, `npm run lint` and `npm run coverage`.

   Then push: `git push -u origin HE-12-booking-endpoint`.
6. Open a pull request to `dev` whose title starts with the story key (`HE-12 Add booking endpoint`), fill in the template and move the story to **In Review**. One story per pull request. The CI check `Pull request title (story key)` fails when the title does not start with `HE-<n>`; edit the title and it runs again. Pull requests from Dependabot and the pull request from `dev` to `main` are not checked.
7. Answer the review. CI runs the build and the tests, and Claude reviews the pull request. Record in the template which of its findings you accepted or rejected, and why.
8. At least one other member approves and CI passes. The author merges. The story moves to **Done** once it meets the [definition of done](#definition-of-done) and the Product Owner accepts it.

Agents never merge. A human approves every pull request.

The story key is what links the work to Jira. GitHub for Jira shows the branch, the commits, the pull request and its CI builds in the development panel of the issue, and GitHub turns every `HE-<n>` in a commit, pull request or comment into a link to the issue.

### Stories

- Write stories in English as `As a <role>, I want to <action>, so that <benefit>`.
- Write only the acceptance criteria that delimit the story. Together they say when the story is done, so write each one as a statement that can be checked as true or false:
  - the concrete values, with the boundary values (for example *for a delivery at 3 km, a long-range scooter with battery 15 % (7.5 km of range) is accepted and 14 % (7.0 km) is refused*); choose values the data can really take (the battery is a whole percentage);
  - the answer of the API in each error case, with its status code (for example *a scooter that is not available → `409`*);
  - the business rule it covers (`BR<n>`), when one applies.
- Start the criteria with **Acceptance criteria** (the story is done when all of them hold). Each criterion is covered by Gherkin scenarios, or by integration tests when it cannot be checked through the API (see the [definition of ready](#definition-of-ready)).
- Each epic is one general theme of the scope; split an epic that grows too broad.
- Work of the *Platform and quality* epic is created as Tasks, not stories. Tasks follow the same branch and pull request workflow.

### Merge rules

- GitHub blocks direct pushes to `dev` and `main`, and blocks the merge until another member has approved and every review conversation is resolved. A new push cancels the approvals already given.
- GitHub also blocks the merge until these checks pass: `Backend (build and tests)`, `Simulator (build and tests)`, `Frontend (lint, tests and build)`, `Quality gate (SonarCloud)` and `Dependencies (vulnerability scan)`. The ruleset of `dev` and `main` requires them from the merge of HE-40 on (the dependency check from the merge of HE-47 on); until then, never merge with CI failing. The quality gate also fails when the backend, simulator or frontend job fails. The gate is SonarCloud, with JaCoCo coverage for the backend and the simulator and Vitest coverage for the frontend, and *Sonar way* on the new code of the pull request: at least 80% coverage, at most 3% duplication, A ratings, security hotspots reviewed. SonarCloud ignores coverage and duplication below 20 new lines. The job `Quality gate (SonarCloud)` fails when the gate fails; the SonarCloud check of the pull request says why. It covers the backend, the simulator and the frontend (HE-187): one SonarCloud project and one analysis, configured in `sonar-project.properties`, so one gate for the three parts. The [SonarCloud dashboard](https://sonarcloud.io/project/overview?id=HiperEats_HiperEats) shows the coverage of each part under *Code*. Pull requests from Dependabot or from forks get no SonarCloud token, so the job passes without an analysis and the reviewer looks closer.
- A separate workflow, [pr-title.yml](.github/workflows/pr-title.yml), checks that the title of every pull request starts with the story key (job `Pull request title (story key)`, HE-188). It skips Dependabot and the pull request from `dev` to `main`, and a skipped job counts as passed. The ruleset of `dev` and `main` requires it from the merge of HE-188 on.
- CI also checks the dependencies on every build (Trivy, HE-47): the job `Dependencies (vulnerability scan)` fails on a HIGH or CRITICAL vulnerability that already has a fixed version. See [When the dependency check fails](#when-the-dependency-check-fails).
- GitHub does not check yet that a pull request to `main` comes from `dev`: check the base and the source branch before you approve or merge.
- Choose **Create a merge commit**, also from `dev` to `main`. Squash would join the failing tests and the code in one commit, and the history would no longer show that the tests came first.
- GitHub deletes the story branch after the merge. The rules of the repository do not allow deleting `dev` or `main`.

### When the dependency check fails

The *Dependencies (vulnerability scan)* job fails when a dependency has a HIGH or CRITICAL vulnerability **that already has a fixed version**. Vulnerabilities with no fix yet are listed in the job log but do not fail it. A new vulnerability can be published at any time, so the job can fail on a pull request that did not touch any dependency.

1. Read the job log: it names the package, the vulnerability and the fixed version.
2. Update that dependency to the fixed version, in its own pull request, so that the other pull requests turn green again after it is merged. If Dependabot already opened a pull request for it, review and merge that one.
3. Only if the fix exists only in a version the team cannot adopt yet (for example a new major), add the vulnerability to `.trivyignore` at the repository root, with the reason and an expiry date, and say so in the pull request:

   ```
   # Fixed only in Spring Boot 5; revisit when we move to it (HE-<n>)
   CVE-YYYY-NNNNN exp:2026-12-31
   ```

   After the expiry date the entry no longer applies and the job fails again, so the exception is reviewed instead of forgotten.

For a failing image check, the job log names the package and the fixed version. The Dockerfiles upgrade the packages of their base image when they are built (`apt-get upgrade` in the backend and the simulator, `apk upgrade` in the frontend), so a new build gets the fixed version as soon as the base image has it. If it does not, add the vulnerability to `.trivyignore` as in step 3 above.

The same scans also run on `dev` every day at 06:00 UTC ([dependency-scan-daily.yml](.github/workflows/dependency-scan-daily.yml), HE-66, HE-864): the dependencies and the container images. A vulnerability published after a merge is found before it blocks a pull request. When one of them fails, the workflow opens the GitHub issue **Daily vulnerability scan failed** with a link to the failed run, or comments on that issue if it is already open. Whoever sees the issue first says so in a comment and fixes it: the dependencies with steps 1 to 3 above, the images with the paragraph above. The issue closes by itself on the next daily run that passes both scans. To close it right after the fix is merged, run the workflow by hand (*Actions*, *Daily vulnerability scan*, *Run workflow* on `dev`). The QA Engineer checks that no such issue stays open.

What the job covers: the Maven dependencies (compile and runtime scopes) of the backend and the simulator, and every npm dependency of the frontend, development dependencies included. It does not scan Maven test dependencies (Testcontainers, Cucumber and the libraries they bring): Dependabot opens pull requests to update them, but nothing checks them for known vulnerabilities: Dependabot alerts cannot match them, because the dependency graph of the repository lists the Maven dependencies without their resolved versions. Dependabot alerts and Dependabot security updates must stay on in the repository settings (Advanced Security).

The images built from the Dockerfiles (backend, frontend and simulator) are scanned by the image job of CI (HE-864, Q6), base image packages included, on every pull request, on every push to `dev` or `main`, and every day on `dev`. The images that `docker-compose.yml` pulls (`postgres:18`, `quay.io/keycloak/keycloak:26.4.2`, `eclipse-mosquitto:2`) are not scanned. Most of the tags of these images and of the base images of the Dockerfiles name only a major version (`postgres:18`, `node:22-alpine`, `eclipse-temurin:21-jre`), so Dependabot proposes no update for them, because new majors are ignored on purpose. Those tags still receive the patched builds of their major: rebuild with `docker compose build --pull` and `docker compose pull` to get them.

## Code style

- **Java:** [Palantir Java Format](https://github.com/palantir/palantir-java-format) (HE-189): the [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html) with four-space indentation and lines of up to 120 characters. Spotless applies it in the backend and the simulator: `./mvnw spotless:apply` formats the code and removes unused imports. CI runs `./mvnw spotless:check` and fails when a file is not formatted. IntelliJ IDEA can format the same way with the *palantir-java-format* plugin.
- Everything in the repository is in English: code, comments, commits, pull requests and documents. Classes are nouns, methods are verbs, tests follow `whenX_thenY` (`whenBatteryBelowRequiredRange_thenBookingIsRefused`).
- Business rules live in the domain/service layer, never in controllers or adapters. The package layout is in [AGENTS.md, section 3](AGENTS.md#3-architecture-rules-backend).
- External systems (telemetry simulator, payment gateway) are reached only through a port interface and its adapter.
- No secrets in the repository. Configuration comes from environment variables or GitHub Secrets.
- **Frontend (React):** [Prettier](https://prettier.io) (HE-189) formats the code, with the settings of `frontend/.prettierrc.json`: two-space indentation, single quotes, no semicolons and lines of up to 120 characters. `npm run format` formats it; CI runs `npm run format:check` and fails when a file is not formatted. The code also passes `npm run lint` (oxlint). Prettier is pinned to one exact version, because a new version can format the same code differently.

### REST API documentation (Swagger)

Every endpoint that a story adds or changes is documented in the same pull request, so the Swagger UI (`/swagger-ui.html`) is complete when the story is done. From HE-495 on, the test `OpenApiIT` checks it, and CI fails when something is missing. Document:

- `@Operation(summary, description)`: the summary is required; the description says what the endpoint does and why it exists, names its story (`HE-<n>`) and the business rules it applies (`BR<n>`).
- One `@ApiResponse` per status code the endpoint can answer, with its cause in the description. A generic description such as `OK` or `Bad Request` does not count.
- `@Parameter(description)` on every path and query parameter.
- `@Schema(description)` on every field of a request body, with its allowed values when they are a fixed set.
- `@SecurityRequirements` on an endpoint that is open without a token. The `401` of the other endpoints is added by `OpenApiConfiguration`, so you do not list it.

The full rules and an example are in [AGENTS.md, section 5](AGENTS.md#5-rest-api-conventions). If an endpoint of a story is still undocumented when the story is reviewed, the review asks for it, and the story is not done.

## Tests

- **Test first (TDD)**, mandatory at least for the business rules (BR): write the test, see it fail for the expected reason, then write the code. Commit the failing tests before the code, in a separate commit. Only the last commit of the pull request has to pass CI. [HE-45](https://github.com/HiperEats/HiperEats/pull/8/commits) is an example: first `HE-45 Add failing tests for the PostgreSQL persistence base`, then `HE-45 Add PostgreSQL, JPA and Flyway with the persistence base`.
- Name tests `whenX_thenY`: the situation and the observable result, not the method called. Tests of a business rule also have a `@DisplayName` that starts with the rule ID. Each test follows Arrange, Act, Assert and checks one behaviour.

  ```java
  @Test
  @DisplayName("BR1: booking refused below the required range")
  void whenBatteryBelowRequiredRange_thenBookingIsRefused() { ... }
  ```

- Unit tests for business logic, with the boundary values of each rule; integration tests (adapters, REST API, and Testcontainers with PostgreSQL 18 and Mosquitto) run separately from unit tests.
- Acceptance criteria of core stories are Gherkin scenarios automated with Cucumber, tagged with the story (`@HE-29`) and the business rule they cover (for example `@BR1`); the exceptions are in the [definition of ready](#definition-of-ready). Times in the scenarios are in Europe/Lisbon, the time zone of the platform.
- Scenarios of stories not implemented yet are tagged `@wip` and left out of the build. When you implement a story, write its steps in `backend/src/test/java/pt/ua/hipereats/acceptance` and remove `@wip` from its feature file.
- Link every test of a story to it, so that Xray shows the story's coverage. The key must be an existing Story or Epic in Jira, the requirement types set up in Xray: a task or a mistyped key can make Xray refuse the import.
  - **Gherkin:** the story tag on the feature (`@HE-29`) is enough; every scenario of the feature covers that story.
  - **JUnit (backend):** annotate each test method with `@Requirement("HE-29")` (`app.getxray.xray.junit.customjunitxml.annotations.Requirement`); on the class it is ignored. A test of a business rule that serves several stories can name them all: `@Requirement({"HE-29", "HE-30"})`.

  On every push to `dev`, CI imports the results of the tests linked to a story into Xray (job *Xray test results*) as a Test Execution of the current iteration's Test Plan, set in the repository variable `XRAY_TEST_PLAN_KEY`. Tests linked to no story (adapters, configuration) and scenarios tagged `@wip` are not imported. The listener of `xray-junit-extensions` writes the reports to `backend/target/xray/`.

  Xray creates a Test the first time it sees one and links it to its story; it recognises it later by its name (class and method in JUnit, feature and scenario in Gherkin). So keep scenario names unique within a feature, and when you rename a linked test, scenario, test class or feature, delete the old Test in Xray: otherwise it stays linked to the story with its last result. The rows of a Scenario Outline are named by their position (`Example #1.2`), so adding or reordering rows renames them too. The runs of a parameterized JUnit test share one name, so Xray does not tell them apart: name the case in the assertion message so a failure says which one.
- The alerts on the SLOs (`infra/prometheus/slo-alerts.yml`, HE-478) have their own tests, with a case on each limit and one just above it. CI runs them in the job *Monitoring (alert rules)*; to run them, in the repository root:

  ```bash
  docker run --rm -v "$PWD/infra/prometheus:/etc/prometheus:ro" -w /etc/prometheus --entrypoint promtool prom/prometheus:v3.16.0 test rules slo-alerts.test.yml
  ```

- Never weaken, skip or delete a test to make a build pass.

## AI use

AI tools are welcome; the responsibility stays with the person who opens the pull request.

- Read, run and test the code before you ask for a review. Only submit what you can explain: anyone on the team may be asked to explain any merged code.
- The same rules apply to all code, including the tests and the review.
- Give agents [AGENTS.md](AGENTS.md) before they change anything.
- In the **AI use** section of the pull request, say what was produced with AI, and which Claude review findings you accepted or rejected and why.
- Pull requests from Dependabot or from forks get no Claude review, because they get no secrets; the review job is skipped, so the human reviewer looks closer (as for SonarCloud).

## Definition of ready

A story is ready, and may enter a sprint at sprint planning, when:

- it follows the [story format](#stories), and its acceptance criteria say when it is done: each one can be checked as true or false and gives its concrete and boundary values, the status code of each error case and, when one applies, the rule it covers (`BR<n>`);
- if it applies business rules, they are referenced by their ID (`BR<n>`) and section 3.2 of the Product Specification gives the values it needs; if a value is missing, ask the Product Owner;
- if it is a core story, every acceptance criterion is covered by at least one Gherkin scenario with the same values and outcome (a Scenario Outline when it has several cases), written and reviewed, tagged with the story (`@HE-<n>`) and the rules (`@BR<n>`): either already in `backend/src/test/resources/features`, still `@wip`, or in the Jira story, to become the first commit of its pull request, tagged `@wip`. The scenario says the outcome in words (*is refused because the scooter is not available*), and its step definition checks the status code of the criterion. Two kinds of criteria are covered by integration tests linked to the story with `@Requirement` instead, and the story says which: those that cannot be checked through the API (for example what happens at start-up, or when Keycloak is unreachable), and the `401` of a request without a token, which is the same on every endpoint;
- its dependencies on other stories are identified and linked in Jira ("is blocked by"), and none of them blocks it now, or the team agreed a workaround, noted in the Jira story and repeated in the pull request;
- the Product Owner and the team have reviewed it at grooming or sprint planning;
- it has story points on the Fibonacci scale, agreed by the team.

Core stories are the user stories of the mandatory MVP. Tasks and the extensions (geofencing and predictive maintenance) are not core stories **(proposal)**.

A task (for example of the *Platform and quality* epic) is ready when it has a clear goal, acceptance criteria and its dependencies identified.

If a story or task you pick is not ready, do not start it: ask the Product Owner, and complete it or pick another one.

## Definition of done

A story is done when:

- its acceptance criteria are met and automated;
- at least for the business rules (BR), the tests were written first (TDD): the failing tests were committed before the code, in a separate commit;
- the required unit and integration tests are written and pass;
- every endpoint the story adds or changes is documented for Swagger (see [REST API documentation](#rest-api-documentation-swagger));
- if it has a user-facing flow, its page in the web UI (`frontend/`) works against the real API, for the roles the story names, and has component tests (Vitest and React Testing Library) that pass. The frontend and the backend of a story come in the same pull request;
- CI is green and the SonarCloud quality gate (HE-40) passes on new code;
- the pull request was approved by another member;
- the Product Owner accepted the increment.

## Reviews

Start each comment with its weight, and say what goes wrong and how to fix it:

- **Important:** must be fixed, or agreed with the reviewer, before the merge. Use *Request changes* only when there is at least one.
- **Minor:** a suggestion; the author decides.

Every conversation must be resolved before the merge, so the author answers the minor ones too.

### Review checklist

- [ ] The pull request title and branch carry the story key.
- [ ] The change does what the story's acceptance criteria ask, and nothing unrelated.
- [ ] Business rules are tested, including boundary values.
- [ ] Every new or changed endpoint is documented for Swagger: summary, description with the story, status codes with their causes, parameters and body fields.
- [ ] A story with a user-facing flow brings its page in this pull request, working against the API, with component tests.
- [ ] No business logic in controllers or adapters.
- [ ] No secrets, credentials or personal data.
- [ ] Names and structure are readable without extra explanation.
- [ ] AI review findings were considered, and the accepted or rejected ones are noted in the pull request.
