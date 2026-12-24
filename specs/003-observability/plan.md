# Implementation Plan: Observability

**Branch**: `feat/003-observability` | **Date**: 2026-12-24 | **Spec**: [spec.md](./spec.md)

**Status**: Approved (2026-12-24)

**Input**: Feature specification from `specs/003-observability/spec.md`

## Summary

The backend publishes its metrics at `/actuator/prometheus`. Spring Boot Actuator already measures requests and the JVM, so most of the work is one dependency and a few settings. The only new code counts created projects in `ProjectService`.

Decisions and rejected alternatives are in [research.md](./research.md).

## Technical Context

**Language/Version**: Java 25

**Primary Dependencies**: Spring Boot 4.2.1 with the existing actuator starter; new: `micrometer-registry-prometheus`, in the version Spring Boot manages (1.18.1)

**Storage**: None. Metrics are kept in memory and start again from zero after a restart, as the spec assumes.

**Testing**: JUnit, Mockito and Micrometer's `SimpleMeterRegistry` for unit tests; MockMvc and Testcontainers for integration tests

**Target Platform**: Linux containers, read by Prometheus inside the cluster

**Project Type**: Web application; only the backend changes

**Performance Goals**: The metrics can be read in under 1 second (SC-002), and the project list keeps its 1-second target while they are read every 15 seconds (SC-003)

**Constraints**: No user content in metrics; no login; not reachable at the public address

**Scale/Scope**: Four API operations, one new counter, one or two backend copies

There are no open NEEDS CLARIFICATION items.

## Constitution Check

*GATE: checked before Phase 0 and again after Phase 1. Both passed.*

| Principle | Result | How the plan meets it |
|-----------|--------|-----------------------|
| I. Simplicity | Pass | One dependency, which turns the existing measurements into the Prometheus format. No metrics class of our own: one counter in the service that creates projects. |
| II. Test-First | Pass | The tests below are written first and must fail. The counter has unit tests without Spring; the endpoint has integration tests on `postgres:18`. Every criterion is mapped below. |
| III. Documented REST API | Pass | The API for the frontend does not change, so neither does the OpenAPI document. Like the health checks, the metrics endpoint is for operating the app and is not part of that API. Its format is described in [contracts/metrics.md](./contracts/metrics.md). |
| IV. Configuration | Pass | The new settings are the same in every environment, so they need no environment variable. There are no secrets. |
| V. Kubernetes | Pass | Metrics in memory are not application state: losing them on a restart breaks nothing, and each copy publishes its own. The feature needs no new manifests. Collecting the metrics does, and that belongs to the monitoring `task` issue. |
| VI. Accessible UI | Not affected | There is no UI change. |

## Project Structure

### Documentation (this feature)

```text
specs/003-observability/
├── spec.md
├── plan.md              # This file
├── research.md
├── quickstart.md
├── contracts/
│   └── metrics.md
├── checklists/
│   └── requirements.md
└── tasks.md             # Created later by /speckit-tasks
```

There is no `data-model.md`, because the feature stores nothing.

### Source Code (repository root)

```text
backend/
├── pom.xml                                    # + micrometer-registry-prometheus
└── src/
    ├── main/java/com/taskflow/project/
    │   └── ProjectService.java                # + the counter
    ├── main/resources/
    │   └── application.yaml                   # + management settings
    └── test/java/com/taskflow/
        ├── MetricsIT.java                     # New: Testcontainers and MockMvc
        └── project/ProjectServiceTest.java    # + counter tests

README.md                                      # + where to find the metrics
```

**Structure Decision**: The counter lives in `project/`, with the code it counts. `MetricsIT` sits beside `ApplicationIT` and `OpenApiIT`, which also test the application as a whole.

## Test Coverage of Acceptance Criteria

| Test | Criteria |
|------|----------|
| `ProjectServiceTest` | AC-003-06, 07 (cannot be saved), 09 |
| `MetricsIT` | AC-003-01 to 08, 10 to 13 |

`MetricsIT` compares each number before and after a call and deletes the projects it creates. Other test classes can share its application and database, so fixed totals or leftover projects would make tests depend on their order (research.md, section 6).

## Delivery Order

1. User Stories 1 and 3 and the edge cases: failing `MetricsIT` tests, then the dependency and settings. The stories share both, so their tests come first together. The tests for AC-003-12 and AC-003-13 check that something is absent, so they pass from the start and guard the settings.
2. User Story 2: failing unit and integration tests, then the counter.
3. README and the quickstart checks.

This is one pull request, and it can be merged before anything is installed in the cluster.

## Not in This Feature

These belong to the monitoring `task` issue and its own pull request:

- Installing Prometheus and Grafana, with `deploy/monitoring/values.yaml`.
- The ServiceMonitor, the alert, and the label and port name on the backend Service. Argo CD cannot apply the first two until the monitoring stack is installed.
- The JVM and TaskFlow dashboards.

The number of tasks created comes with feature 002.

## Complexity Tracking

No constitution violations to justify. The plan adds no service, datastore or framework.
