# TaskFlow Constitution

TaskFlow is a learning project: a small task tracker built to learn its stack end to end.
When two options both meet the spec, prefer the one that is easier to understand and explain.

## Core Principles

### I. Simplicity Over Cleverness

- Every change MUST implement only what an approved spec or a labelled issue asks for.
- An abstraction, layer or dependency MUST solve a problem that exists in the current feature,
  not an anticipated one.
- A plan that adds a new service, datastore or framework MUST record the reason and the simpler
  alternative it rejected in its Complexity Tracking section.

**Rationale**: Code that is easy to read teaches the stack; speculative code hides it.

### II. Test-First (NON-NEGOTIABLE)

- A failing test MUST exist before the production code that makes it pass.
- Service logic MUST have unit tests that run without a Spring context, database or network.
- Repositories and REST endpoints MUST have integration tests that use Testcontainers with the
  same database engine as production; in-memory substitutes such as H2 MUST NOT be used.
- Every acceptance criterion in a spec MUST be covered by at least one automated test.
- A bug fix MUST start with a test that reproduces the bug.

**Rationale**: Tests written first prove that the spec is testable and that the code meets it.

### III. Documented REST API

- The backend MUST expose its functionality to the frontend as JSON over REST, under a versioned
  path (`/api/v1`).
- Every endpoint MUST appear in the generated OpenAPI document with its request, response and
  error shapes.
- Controllers MUST accept and return DTOs, never persistence entities.
- Invalid input and failures MUST return the matching 4xx or 5xx status and one consistent error
  format, without stack traces or internal details.

**Rationale**: A documented contract lets the frontend and backend change independently.

### IV. Environment Configuration, No Secrets in Git

- Any value that differs between environments MUST be read from environment variables.
- Passwords, tokens, keys and other secrets MUST NOT be committed, including in tests, examples,
  manifests and specs. Example files such as `.env.example` MUST contain placeholders only.
- An application MUST fail at startup with a clear message when required configuration is missing.
- A secret that reaches git MUST be revoked and replaced; deleting the commit is not enough.

**Rationale**: The repository is public, and one image must run unchanged in every environment.

### V. Deployable to Kubernetes

- Each application MUST run as a container and keep no state in memory or on local disk that a
  restart or a second replica would break.
- Each backend service MUST expose liveness and readiness endpoints and shut down gracefully.
- Schema changes MUST run automatically through migrations, with no manual deployment step.
- Once the base manifests exist in `deploy/k8s/`, a feature that needs new configuration or
  infrastructure MUST update them in the same pull request.

**Rationale**: Deployability is cheap to keep from the first feature and expensive to add later.

### VI. Accessible UI Basics

- Every interactive element MUST be reachable and usable with the keyboard, with visible focus.
- Every form field MUST have a label, and its errors MUST be shown as text linked to the field.
- Pages MUST use semantic HTML; ARIA MUST be added only where native elements are not enough.
- Text MUST meet WCAG 2.2 AA contrast, and color MUST NOT be the only way to convey information.

**Rationale**: These basics cost little when built in and cover the most common barriers.

## Technology and Structure Constraints

- `backend/` and `notification-service/`: Java 25, Spring Boot 4.2, Maven.
- `frontend/`: React 19, TypeScript, Vite.
- Persistence: PostgreSQL. Every schema change MUST be a new Flyway migration; an applied
  migration MUST NOT be edited.
- Backend code MUST be packaged by feature (for example `project/`, `task/`, `auth/`), with DTOs
  written as records.
- Replacing a technology listed here requires an amendment to this constitution.

## Development Workflow

- Features MUST follow the Spec Kit order: specify, clarify (optional), plan, tasks, analyze
  (optional), implement. Code MUST NOT be written before the spec and plan are approved.
- Issues labelled `bug` or `task` (fixes, CI, tooling) need an issue and a failing test instead of
  a spec. Where no automated test is possible, as with documentation, the pull request MUST state
  how the change was checked.
- When code and spec disagree, the spec MUST be corrected or confirmed first, then the code.
- Changes MUST reach `main` through a pull request that closes an issue, with the relevant tests
  and linters passing. A feature's specs and code ship in the same pull request.

## Governance

- **Authority**: This constitution takes precedence over other project practices. `CLAUDE.md`
  holds day-to-day guidance and commands; where the two conflict, this document applies and
  `CLAUDE.md` MUST be corrected.
- **Amendments**: A change to this document MUST be made in its own pull request that explains the
  reason and lists any existing specs, plans or code that need to follow.
- **Versioning**: MAJOR for removing or redefining a principle, MINOR for adding a principle or
  section or materially expanding one, PATCH for clarifications and wording.
- **Compliance**: Every plan MUST pass its Constitution Check before tasks are generated, and every
  pull request review MUST check the change against these principles. An exception MUST be
  justified in the plan's Complexity Tracking section, or in the pull request if there is no plan.
  Principle II and the ban on committed secrets allow no exceptions.

**Version**: 1.0.0 | **Ratified**: 2026-12-19 | **Last Amended**: 2026-12-19
