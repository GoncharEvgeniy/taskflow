# Implementation Plan: Login

**Branch**: `feat/004-auth` | **Date**: 2026-12-26 | **Spec**: [spec.md](./spec.md)

**Status**: Approved (2026-12-26); amended 2026-12-26 with the findings of `/speckit-analyze`

**Input**: Feature specification from `specs/004-auth/spec.md`

## Summary

Keycloak handles accounts and the login page. The frontend sends signed-out users there and adds the token it gets back to every API call. The backend checks the token and finds the user by the permanent id in it. `ProjectService` already limits everything to the current user, so it does not change. The default user of feature 001 becomes alice and keeps the existing projects.

Decisions and rejected alternatives are in [research.md](./research.md).

## Technical Context

**Language/Version**: Java 25 (backend); TypeScript 6.0 on Node 26 (frontend build)

**Primary Dependencies**:

- New in the backend: `spring-boot-starter-security-oauth2-resource-server` and its `-test` starter, in the versions Spring Boot 4.2.1 manages (Spring Security 7.2.1)
- New in the frontend: `oidc-client-ts` 3.5, `react-oidc-context` 3.3
- New service: Keycloak 26.8

**Storage**: PostgreSQL 18, one new column (`V3`). Keycloak in development mode keeps its own data inside its container.

**Testing**: as before, plus one integration test with a real Keycloak in Testcontainers

**Target Platform**: Linux containers in Docker Compose and on minikube; current desktop and mobile browsers

**Project Type**: Web application (REST backend and single-page frontend)

**Performance Goals**: The project list stays visible within 1 second for a signed-in user (SC-002). The new cost is one lookup by a unique index for each request.

**Constraints**: No passwords in git; no redirect to the login page after a 401; signing out reaches every tab within 1 second; health checks and metrics stay open

**Scale/Scope**: Two test users, one realm, one client, four existing API operations

There are no open NEEDS CLARIFICATION items.

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1. Both passed, with one justified exception to Principle V.*

| Principle | Result | How the plan meets it |
|-----------|--------|-----------------------|
| I. Simplicity | Pass | Standard libraries on both sides. One class for the security rules, one component for the login screen, no change to the service. No roles, no `/me`, no load-test client. The new service is recorded below. |
| II. Test-First | Pass | Each change follows a failing test. Every criterion is mapped below. Database tests use `postgres:18`, the realm file is tested with a real Keycloak, and the frontend's startup check with the real image. |
| III. Documented REST API | Pass | 401 is added to the contract, the OpenAPI document and the generated types. Every error, including a failed token check, uses the usual problem format. |
| IV. Configuration | Pass | Addresses come from environment variables and are checked at startup. Passwords come from `.env` or a Secret, and Keycloak does not start without them. The realm file holds only a placeholder. |
| V. Kubernetes | Exception | Manifests for the base and both overlays are in the same pull request. The backend stays stateless. Keycloak in development mode loses its sessions on a restart; see Complexity Tracking. |
| VI. Accessible UI | Pass | Native buttons, messages as text with `role="alert"`, visible focus from the existing styles. |

## Project Structure

### Documentation (this feature)

```text
specs/004-auth/
├── spec.md
├── plan.md              # This file
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── login.md
├── checklists/
│   └── requirements.md
└── tasks.md
```

Older documents change too, because they describe how the app behaves now:

- `specs/001-projects/contracts/projects-api.yaml`: 401 and the bearer scheme on all four operations. `OpenApiIT` compares the backend with this file.
- `specs/003-observability/spec.md` (FR-002, AC-003-02, AC-003-05) and `contracts/metrics.md`: requests that end before they reach an operation are counted under the path `UNKNOWN` (research.md, section 6).
- `quickstart.md` of both features: signing in first, and 401 instead of 404 for `/actuator/env`.

### Source Code (repository root)

```text
backend/
├── pom.xml                                        # + two starters
└── src/
    ├── main/java/com/taskflow/
    │   ├── TaskFlowApplication.java               # + OIDC_ISSUER and OIDC_JWKS are required
    │   ├── auth/SecurityConfig.java               # New: what needs a token, and how failures are reported
    │   ├── common/ApiExceptionHandler.java        # + 401; a failed token check is a 500
    │   └── user/CurrentUser.java                  # Finds the user by the token, or adds a row
    ├── main/resources/
    │   ├── application.yaml                       # + issuer and key addresses
    │   └── db/migration/V3__add_user_subject.sql  # New
    └── test/
        ├── java/com/taskflow/
        │   ├── SignedInAsAlice.java               # New: test setup that adds alice's token to every request
        │   ├── MigrationIT.java                   # New: V3 on a database with older projects
        │   ├── ApplicationIT.java, MetricsIT.java, OpenApiIT.java   # Adjusted
        │   ├── common/ApiExceptionHandlerTest.java # + 401, and a failed token check
        │   ├── auth/SecurityIT.java               # New: tokens signed by the test, on a real port
        │   ├── auth/KeycloakIT.java               # New: the realm file in a real Keycloak
        │   ├── user/CurrentUserIT.java            # New
        │   └── project/ProjectApiIT.java, ProjectRepositoryIT.java  # Adjusted, + alice and bob
        └── resources/config/application.yaml      # New: unused login addresses for the tests

frontend/
├── package.json                                   # + two libraries
├── image.test.sh                                  # New: starts the image with and without OIDC_AUTHORITY
├── nginx.conf.template                            # + /config.json
├── docker-entrypoint.d/05-check-env.sh            # + OIDC_AUTHORITY is required
├── public/config.json                             # New: for development
└── src/
    ├── main.tsx                                   # + AuthProvider and RequireLogin around App
    ├── main.test.tsx                              # New: return from the login page, missing /config.json
    ├── index.css                                  # + header and session message
    ├── test/servers.ts                            # New: stand-ins for the login server and the API in tests
    ├── api/http.ts                                # + token on every request, reports a 401
    ├── api/types.ts                               # Generated again
    └── auth/
        ├── userManager.ts                         # New: reads /config.json, sets up the library
        ├── RequireLogin.tsx                       # New: redirect, header, messages, other tabs
        └── *.test.ts, *.test.tsx

deploy/
├── docker/docker-compose.yml, .env.example        # + keycloak, settings, two passwords
└── k8s/
    ├── base/
    │   ├── keycloak/taskflow-realm.json           # New: also mounted by Compose
    │   ├── keycloak.yaml                          # New: Deployment, Service, Ingress
    │   └── kustomization.yaml, config.yaml, frontend.yaml
    └── overlays/prod/kustomization.yaml           # + its own addresses

.github/workflows/ci.yml                           # + image.test.sh in the frontend job
README.md                                          # + passwords, Secret, test users
```

**Structure Decision**: The security rules get the package `auth/`, which the constitution names. `CurrentUser` stays in `user/`, because projects depend on it and not on how the login works. The realm file lives in the Kustomize base, because Kustomize cannot read it from anywhere else.

`App` and everything inside it stay unchanged.

## Test Coverage of Acceptance Criteria

| Test | Criteria |
|------|----------|
| `SecurityIT` | AC-004-10, 11, 22, 23 |
| `ApiExceptionHandlerTest` | AC-004-10, 22 |
| `KeycloakIT` | AC-004-02, 12, 13, 14, 24, 26, and that alice is user 1 (AC-004-28) |
| `MigrationIT` | AC-004-28 |
| `CurrentUserIT` | AC-004-04, 25, and two first requests at once |
| `ProjectApiIT` | AC-004-07, 08, 09 |
| `RequireLogin.test.tsx` | AC-004-01, 02, 03, 05, 06, 13, 15 to 22, 27, 29, 30 |
| `userManager.test.ts`, `main.test.tsx` | AC-004-02 and 19: the return from the login page, and a missing `/config.json` |
| `http.test.ts` | AC-004-06: the current token is sent; AC-004-16 and 22: a 401 is reported, a 500 is not |
| `ApplicationIT`, `OpenApiIT`, `MetricsIT` | Required settings; the 401 and the bearer scheme in the contract; metrics readable without a token |
| `image.test.sh` | `/config.json` and the required setting `OIDC_AUTHORITY` |

There are no browser tests yet, so [quickstart.md](./quickstart.md) repeats the login, the sign-out across tabs and the keyboard checks in a real browser. It also covers the cluster part of AC-004-26.

Existing tests keep working with user 1, who is now alice. They change only where they insert a user, expect the default user, or need a token. One test in `http.test.ts` must wait for the request to start before it cancels it, because the token is read first.

## Delivery Order

1. **Login server**: realm file and Compose service, then `KeycloakIT` up to receiving a token. This comes first because nothing about it has been tried yet. If Keycloak does not keep the fixed ids, the plan for alice's projects has to change.
2. **Backend, shared by all stories**: security rules and errors, required settings, the 001 contract, the 003 correction, generated types.
3. **User Story 1**: migration and `CurrentUser`; in the frontend `/config.json`, token on requests and `RequireLogin`.
4. **User Story 2**: the tests with alice and bob.
5. **User Story 3**: sign out, ended sessions, other tabs.
6. **Kubernetes and documents**: manifests, both overlays, README, quickstart checks.

This is one pull request, and it closes the three story issues. As soon as the backend asks for a token, the old frontend stops working, so neither can be released alone.

## Release

1. Create the Secret `keycloak-secrets` in the cluster **before** the merge. Argo CD applies the manifests right after it, and Keycloak cannot start without the Secret.
2. Merge, and wait until Keycloak is ready.
3. Approve the release. Argo CD then rolls out the new images, and the migration runs.

## Not in This Feature

- Everything the spec lists as out of scope.
- Keycloak in production mode with its own database. This is needed before anyone but the test users has an account, and before the prod overlay is used.
- Browser tests, which come with feature 007.

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| New service: Keycloak (Principle I) | The spec asks for it. It keeps passwords and login sessions out of our code. | A login form in the backend: we would store passwords and build sessions, renewal and sign-out ourselves. |
| Keycloak loses its sessions on a restart and runs as one copy (Principle V) | Development mode needs no database, certificate or manual step. A restart costs one new sign-in. Accounts come back from the realm file, and projects are kept. | A database for Keycloak: must be created by hand on the existing Postgres, which Principle V also rules out, and protects only two test accounts. |
