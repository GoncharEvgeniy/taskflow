# Implementation Plan: Projects

**Branch**: `feat/001-projects` | **Date**: 2026-12-19 | **Spec**: [spec.md](./spec.md)

**Status**: Approved (2026-12-19); amended 2026-12-20 to generate the frontend API types (research.md section 13)

**Input**: Feature specification from `specs/001-projects/spec.md`

## Summary

Users can create, list, edit and delete projects. The backend offers four REST operations under `/api/v1/projects`, backed by PostgreSQL. The frontend is one page with the project list, a create/edit form and a delete confirmation.

This is the first feature, so it also creates the backend and frontend apps and the local Docker stack. Decisions and rejected alternatives are in [research.md](./research.md).

## Technical Context

**Language/Version**: Java 25 (backend); TypeScript 6.0 on Node 26 (frontend build)

**Primary Dependencies**:

- Backend: Spring Boot 4.2.1 with the webmvc, data-jpa, validation, flyway and actuator starters; springdoc-openapi 3.3.0
- Frontend: React 19.3, Vite 8, TanStack Query 5, React Router 8; openapi-typescript 7.13.0, run with `npx` and not installed

**Storage**: PostgreSQL 18, with the schema managed by Flyway

**Testing**:

- Backend: JUnit and Mockito for unit tests; MockMvc and Testcontainers 2 for integration tests
- Frontend: Vitest 5, React Testing Library, jsdom

**Target Platform**: Linux containers; current desktop and mobile browsers

**Project Type**: Web application (REST backend and single-page frontend)

**Performance Goals**: With up to 100 projects, the list is visible within 1 second, and a change shows within 1 second, in at least 95% of attempts (SC-002, SC-003)

**Constraints**: No paging and no limit on projects; no login; keyboard-only use must work; no secrets in git

**Scale/Scope**: One default user, about 100 projects, one page, four API operations, two tables

There are no open NEEDS CLARIFICATION items.

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1. Both passed.*

| Principle | Result | How the plan meets it |
|-----------|--------|-----------------------|
| I. Simplicity | Pass | One page, one service class, no mapper library, no form library, no API mocking library. Actuator is the only dependency not in the request; Principle V needs it. |
| II. Test-First | Pass | Each production class follows a failing test. Service unit tests use no Spring context. Repository and API tests use the same `postgres:18` image as the local stack. Every criterion is mapped below. |
| III. Documented REST API | Pass | Four operations under `/api/v1`, record DTOs, a generated OpenAPI document that the frontend types come from, and one problem format for every error. |
| IV. Configuration | Pass | Required settings come only from environment variables. Each app checks them at startup and stops with a message naming any that are missing or blank. Only `.env.example` with placeholders is committed. |
| V. Kubernetes | Pass | Both apps have images, the backend is stateless with probes and graceful shutdown, and migrations run at startup. `deploy/k8s/base` has no manifests yet, so none are updated. |
| VI. Accessible UI | Pass | Native buttons, labels and `<dialog>`; errors linked to fields; visible focus; AA contrast; accessibility lint rules. |

## Project Structure

### Documentation (this feature)

```text
specs/001-projects/
├── spec.md
├── plan.md              # This file
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── projects-api.yaml
├── checklists/
│   └── requirements.md
└── tasks.md             # Created later by /speckit-tasks
```

### Source Code (repository root)

```text
backend/
├── pom.xml, mvnw, mvnw.cmd, .mvn/
├── Dockerfile
└── src/
    ├── main/java/com/taskflow/
    │   ├── TaskFlowApplication.java           # Also checks the required settings and sets UTC
    │   ├── common/
    │   │   └── ApiExceptionHandler.java       # One error format for the whole API
    │   ├── user/
    │   │   └── CurrentUser.java               # Returns the default user's id until feature 004
    │   └── project/
    │       ├── Project.java                   # Entity
    │       ├── ProjectRepository.java
    │       ├── ProjectService.java
    │       ├── ProjectController.java
    │       ├── ProjectRequest.java            # Record, used by create and update
    │       ├── ProjectResponse.java           # Record
    │       ├── ProjectNotFoundException.java
    │       └── ProjectNameTakenException.java
    ├── main/resources/
    │   ├── application.yaml
    │   └── db/migration/V1__create_app_user_and_project.sql
    └── test/java/com/taskflow/
        ├── PostgresTestConfiguration.java
        ├── common/ApiExceptionHandlerTest.java
        └── project/
            ├── ProjectRequestTest.java        # Unit: trimming and validation
            ├── ProjectServiceTest.java        # Unit: Mockito, no Spring context
            ├── ProjectRepositoryIT.java       # Testcontainers
            └── ProjectApiIT.java              # Testcontainers and MockMvc

frontend/
├── package.json, vite.config.ts, tsconfig.json, eslint.config.js, index.html
├── Dockerfile, nginx.conf.template
├── docker-entrypoint.d/05-check-env.sh        # Stops the container if BACKEND_URL is missing or has a path
└── src/
    ├── main.tsx, App.tsx, index.css           # App holds the router and query client
    ├── api/
    │   ├── http.ts                            # fetch wrapper that turns problems into ApiError
    │   └── types.ts                           # Generated from the backend's OpenAPI document, never edited by hand
    └── projects/
        ├── projectsApi.ts                     # API calls and query hooks
        ├── ProjectsPage.tsx                   # Loading, error, empty and list states
        ├── ProjectForm.tsx                    # Shared by create and edit
        ├── ProjectDescription.tsx             # Two-line text with Show more / Show less
        ├── DeleteProjectDialog.tsx
        └── *.test.tsx                         # Next to the component they test

deploy/docker/
├── docker-compose.yml                         # postgres, backend, frontend
└── .env.example
```

**Structure Decision**: Use the existing `backend/`, `frontend/` and `deploy/docker/` directories, packaged by feature as the constitution requires. `notification-service/`, `e2e/`, `loadtest/` and `deploy/k8s/` are not touched.

## Test Coverage of Acceptance Criteria

| Test | Criteria |
|------|----------|
| `ProjectRequestTest` | AC-001-05, 06, 07, 09, 12, 27 |
| `ProjectServiceTest` | AC-001-08, 11, 13, 21, 25, 26 |
| `ProjectRepositoryIT` | AC-001-02 (order), 08, 13, 14, 20, 22 |
| `ProjectApiIT` | AC-001-02 to 14, 17, 20, 21, 22, 25 to 28 |
| `ProjectsPage.test.tsx` | AC-001-01, 02, 03, 10, 11, 17, 19, 21, 23, 24, 25, 32 |
| `ProjectForm.test.tsx` | AC-001-04 to 09, 12, 13, 15, 24, 26, 27 |
| `ProjectDescription.test.tsx` | AC-001-29, 30, 31 |
| `DeleteProjectDialog.test.tsx` | AC-001-16, 17, 18, 24 |

jsdom does not lay out text, so the AC-001-29 and AC-001-30 tests supply element heights. [quickstart.md](./quickstart.md) repeats those two checks in a real browser, along with speed and keyboard use.

## Delivery Order

1. Backend app, migration and test setup.
2. Frontend app with lint, type check, test setup and generated API types.
3. User Story 1: create and list, backend then frontend.
4. User Story 2: edit.
5. User Story 3: delete.
6. Docker images, local stack and the quickstart checks.

## Not in This Feature

- GitHub Actions: CI is tooling, so it needs its own `task` issue under the constitution. That includes the check that `types.ts` is up to date.
- Kubernetes manifests, browser end-to-end tests and load tests.
- Moving the default user's projects to a real account, which feature 004 decides.

## Complexity Tracking

No constitution violations to justify. PostgreSQL, Spring Boot and React are fixed by the constitution, so the plan adds no service, datastore or framework beyond it.
