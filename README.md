# HiperEats

[![CI](https://github.com/HiperEats/HiperEats/actions/workflows/ci.yml/badge.svg?branch=dev)](https://github.com/HiperEats/HiperEats/actions/workflows/ci.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=HiperEats_HiperEats&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=HiperEats_HiperEats)

## Project abstract

**HiperEats** is a managed e-scooter fleet-as-a-service for food delivery from hypermarket food courts.

HiperEats owns a fleet of electric scooters and supplies it as a managed service to a (fictional) hypermarket chain with restaurants and take-away counters. Couriers book a scooter at their store's hub, deliver meals to nearby customers and return it to the hub. HiperEats manages the vehicle lifecycle and handles maintenance within the agreed SLA. The hypermarket chain, as the institutional client, sets the rules of use and follows usage reports and business and technical KPIs.

Vehicle state is driven by telemetry from a separate fleet simulator (battery, position, lock state, faults), and payments go through Stripe in test mode.

This is the group project of the Software Testing and Quality (TQS) course, University of Aveiro, 2026/27.

## Run locally

Start Docker with Compose. From the repository root, create `.env` if it does not already exist:

```bash
cp .env.example .env
```

Set `POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_CLIENT_SECRET` (at least 32 characters), `FIRST_ADMIN_EMAIL` and `FIRST_ADMIN_PASSWORD` (at least 8 characters and different from the email) in `.env`. Keep `.env` local.

Build and start the application in the background:

```bash
docker compose up --build -d
```

Open the [web app](http://localhost:3000) and sign in with the first admin credentials from `.env`. The [backend status](http://localhost:8080/api/status) and [Swagger UI](http://localhost:8080/swagger-ui.html) are also available locally.

Run `docker compose down` to stop the stack and keep its data. See [CONTRIBUTING.md](CONTRIBUTING.md#set-up-the-project) for development setup and troubleshooting.

## Project team

| Name | Student no. | Role |
|---|---|---|
| André Martins | 119136| QA Engineer, DevOpsMaster |
| Daniel Rodrigues | 125414 | Team Coordinator |
| Martim Travesso | 125925 | Product Owner |

Every member is also a developer.

## Project bookmarks

| Resource | Link |
|---|---|
| Jira backlog | [HiperEats backlog](https://hipereats.atlassian.net/jira/software/projects/HE/boards/2/backlog) |
| Test progress dashboard (Xray) | [HiperEats – Test progress](https://hipereats.atlassian.net/jira/dashboards/10001): story coverage, test execution results and open test issues per iteration |
| API documentation (Swagger UI) | http://deti-tqs-19.ua.pt:8080/swagger-ui.html (UA network or VPN); locally <http://localhost:8080/swagger-ui.html>. OpenAPI description at `/v3/api-docs` |
| Static analysis dashboard (SonarCloud) | [HiperEats on SonarCloud](https://sonarcloud.io/summary/new_code?id=HiperEats_HiperEats) |
| Observability dashboard (Grafana) | [HiperEats - SLOs](http://deti-tqs-19.ua.pt:3002/d/hipereats-slos) (UA network or VPN): API latency, error rate, telemetry lag and availability against the SLOs; see [docs/deployment.md](docs/deployment.md#observability-he-478) |
| Deployed application | http://deti-tqs-19.ua.pt:3000 (UA network or VPN), deployed from `main` by the [CD workflow](.github/workflows/cd.yml); see [docs/deployment.md](docs/deployment.md) |
| Presentation | [HiperEats - Presentation.pdf](docs/HiperEats%20-%20Presentation.pdf) |
| Demo video | [HiperEats - Demo.mp4](docs/HiperEats%20-%20Demo.mp4) |

## Architecture

The backend is one deployable built with ports and adapters: the domain and services never call the fleet simulator, Stripe, Keycloak or the database directly, only through their ports.

**Logical view:** modules, ports and adapters, the main technology of each building block and where it runs: the web UI in the user's browser, the backend, database, MQTT broker and fleet simulator each in its own container, and Stripe as an external service.

**Authentication (HE-195):** Keycloak, in its own container, checks who the user is and issues the access tokens; the backend keeps deciding what each user can do (role and active account) from its own database.

![HiperEats logical view](docs/architecture/logical-view.png)

**Deployment view:** the containers run with Docker Compose on one host, the VM deti-tqs-19.ua.pt; every change to `main` is deployed there once CI passes ([docs/deployment.md](docs/deployment.md)).

![HiperEats deployment view](docs/architecture/deployment-view.png)

## Repository structure

```
backend/      Spring Boot (Java 21) platform
frontend/     web UI (React)
simulator/    fleet telemetry simulator (own container)
docs/         Product Specification report, QA Manual, presentation (PDF), demo video, architecture diagrams
.github/      CI workflows, pull request template, Dependabot
AGENTS.md     instructions for AI agents
CONTRIBUTING.md  code style, workflow and review checklist
```
