# Minutes: authentication with Keycloak

**Date:** 30 November 2026
**Participants:** Martim, Daniel, André (decided in the team chat)
**Next checkpoint:** 4 December 2026

## 1. Purpose

Decide who checks the users' identity. Until now the backend kept the password hashes (bcrypt) and signed its own access tokens with `JWT_SECRET` (HE-28).

## 2. Decisions

Daniel proposed it; André and Martim approved it. Jira: HE-195.

| # | Topic | Decision |
|---|---|---|
| 1 | Authentication | Keycloak checks who the user is: it keeps the passwords and issues the access tokens of the realm `hipereats`. The backend no longer stores passwords or signs tokens. |
| 2 | Authorization | Stays in the backend: the role, the store and whether the account is active come from our `user_accounts` table, found by the email of the token. The roles of Keycloak are never used. |
| 3 | Log-in form | We keep our own log-in page: `POST /api/v1/sessions` with email and password, and the backend asks Keycloak for the token. The frontend (HE-184) does not change. |
| 4 | Creating accounts | Creating an account (HE-35) also creates its identity in Keycloak, through its Admin API, behind an outbound port (`IdentityProvider`), like Stripe. |
| 5 | Deactivating accounts | Stays in our database only (HE-36). Keycloak checks the password first, so "deactivated" is only told to whoever knows the password; disabling the user in Keycloak would tell anyone who types the email that the account exists. |
| 6 | Tests | Integration tests use a real Keycloak in Testcontainers with the realm of the repository, like PostgreSQL and Mosquitto. |

## 3. Consequences

- Every member adds `KEYCLOAK_ADMIN_PASSWORD` and `KEYCLOAK_CLIENT_SECRET` to their `.env` (see `.env.example`); `JWT_SECRET` is no longer used.
- `docker compose up` starts Keycloak too; its admin console is on `localhost:8081`.
- The first admin of a new installation is created by HE-35.

## 4. Who does what

| Task | Owner |
|---|---|
| Backend, realm, Docker Compose, tests and docs (HE-195) | Martim |
| Draw Keycloak in the logical and deployment diagrams (`docs/architecture`, figures 4 and 6 of the Product Specification) | André |
| Keycloak in the deployment environment: production mode with PostgreSQL, secrets in the environment (HE-190) | André |
| QA Manual: Keycloak in the integration tests (Testcontainers) | Daniel |
