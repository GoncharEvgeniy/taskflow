---

description: "Task list for feature 003, Observability"
---

# Tasks: Observability

**Input**: Design documents from `specs/003-observability/`

**Prerequisites**: [plan.md](./plan.md), [spec.md](./spec.md), [research.md](./research.md), [contracts/metrics.md](./contracts/metrics.md)

**Tests**: Required, and written first. Each group of test tasks comes directly before the task that makes it pass.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can start alongside other work, because it uses different files and needs no unfinished task
- **[Story]**: The user story the task belongs to (US1, US2, US3)

## Test-First Rule

Write the tests, run them and see them fail because the behaviour is missing. Then write only enough to make them pass. A compile error caused by a constructor that does not exist yet counts as failing. If a new test passes straight away, find out why before going on.

Name each test after the criterion it covers, for example `AC-003-06: creating a project counts it`.

## Path Conventions

- Backend code: `backend/src/main/java/com/taskflow/`; tests: `backend/src/test/java/com/taskflow/`
- Unit tests end in `Test`; tests that need Docker end in `IT`

---

## Phase 1: User Story 1 - See how the API is doing (Priority: P1) 🎯 MVP

**Goal**: The metrics can be read, and show the number, outcome and speed of requests for each API operation

**Independent Test**: Call an operation, read the metrics, and find the calls under that operation

User Story 3 needs the same dependency, so its test is written here too, before that dependency exists.

- [X] T001 [US1] Write failing tests in `backend/src/test/java/com/taskflow/MetricsIT.java`, following research.md section 6: the metrics are readable without a login in the Prometheus text format (AC-003-01); calls are counted by method, path and status (AC-003-02); an operation has time limit buckets, including `+Inf` (AC-003-03); updates of two projects are counted under `/api/v1/projects/{id}`, and neither id appears (AC-003-04); an unexpected error is counted with status 500 (AC-003-05); every metric has the `application` label (AC-003-11); a project's name and description do not appear (AC-003-12); `env`, `beans`, `configprops`, `loggers`, `metrics`, `info` and `heapdump` give 404 (AC-003-13, which passes from the start and guards the exposure setting)
- [X] T002 [US3] Add a failing test to `backend/src/test/java/com/taskflow/MetricsIT.java`: memory, garbage collection, threads and uptime are there, by the names in contracts/metrics.md (AC-003-10)
- [X] T003 [US1] Make T001 and T002 pass with `micrometer-registry-prometheus` in `backend/pom.xml` and the exposure, histogram and label settings in `backend/src/main/resources/application.yaml` (research.md sections 1 to 4)

**Checkpoint**: User Stories 1 and 3 work, and all tests pass

---

## Phase 2: User Story 2 - See how many projects are created (Priority: P2)

**Goal**: The metrics show how many projects were created since the backend started

**Independent Test**: Create a project and see the number go up by one; try the same name again and see that it does not change

- [X] T004 [US2] Add failing tests to `backend/src/test/java/com/taskflow/project/ProjectServiceTest.java`, using `SimpleMeterRegistry`: the number is 0 at the start (AC-003-09); a saved project counts (AC-003-06); a taken name and a database failure do not (AC-003-07)
- [X] T005 [US2] Add failing tests to `backend/src/test/java/com/taskflow/MetricsIT.java`: a create raises `taskflow_project_creations_total` by one (AC-003-06); a taken name, invalid input and an unexpected error do not (AC-003-07); an edit and a delete do not (AC-003-08)
- [X] T006 [US2] Make T004 and T005 pass with the counter in `backend/src/main/java/com/taskflow/project/ProjectService.java` (research.md section 5)

**Checkpoint**: All three user stories work, and all tests pass

---

## Phase 3: Polish

**Purpose**: Documentation and final checks

- [X] T007 [P] Add where to find the metrics to `README.md`, linking to `specs/003-observability/contracts/metrics.md`
- [X] T008 Run section 1 of `specs/003-observability/quickstart.md` and fix any failure
- [X] T009 Run sections 2 to 4 of `specs/003-observability/quickstart.md`, and report the results, including speed (SC-002, SC-003), in the pull request, naming any that were not done

---

## Dependencies and Execution Order

```text
US1 and US3 (T001-T003) → US2 (T004-T006) → Polish (T007-T009)
```

- **US3** has no code of its own. The dependency added in T003 delivers it.
- **US2** needs T003, because its integration tests read the metrics endpoint.
- T007 can be done at any time. The other tasks run in order, because they share `MetricsIT.java`.

## Implementation Strategy

1. **MVP**: T001 to T003. The backend can already be monitored.
2. **Add User Story 2**, then check it on its own.
3. **Finish** with Polish. The specs and code ship in one pull request, as the constitution requires.

## Notes

- Docker must be running for `MetricsIT`.
- SC-001 and SC-004 have no task of their own: AC-003-02, 03 and 05 cover the first, and AC-003-06 and 07 the second.
- Prometheus, Grafana, the alert and the dashboards are in the monitoring `task` issue.
