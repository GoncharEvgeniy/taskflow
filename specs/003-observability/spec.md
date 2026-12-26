# Feature Specification: Observability

**Feature Branch**: `feat/003-observability`

**Created**: 2026-12-24

**Status**: Approved (2026-12-24)

**Input**: User description: "The backend publishes metrics for Prometheus at /actuator/prometheus: request count and latency histogram per endpoint, JVM metrics, and the number of projects created. A project that fails to save is not counted. Every metric carries the label application=taskflow-backend. Out of scope: dashboards, alerts and the monitoring stack (separate task issue)."

In this spec, the **operator** is the person who runs TaskFlow, and the **monitoring system** is the program that reads the metrics for them.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - See how the API is doing (Priority: P1)

An operator wants to know how busy the API is, how fast it answers and how often it fails, for each operation, without reading logs or asking users.

**Why this priority**: Slow or failing requests are what users notice first. The dashboards and the alert that follow this feature are built on these numbers.

**Independent Test**: Call an API operation a few times, read the metrics, and confirm that the calls are counted under that operation with their outcome and response times.

**Acceptance Scenarios**:

- **AC-003-01**: **Given** the backend is running, **When** the monitoring system reads the metrics without logging in, **Then** it gets them in the format Prometheus reads.
- **AC-003-02**: **Given** an API operation has been called, **When** the metrics are read, **Then** the number of requests for that operation has gone up by the number of calls, counted separately for each method, path and response status. Calls without a valid login end before they reach an operation, so they are counted by method and status only.
- **AC-003-03**: **Given** an API operation has been called, **When** the metrics are read, **Then** they show how many of its requests finished within each of a series of time limits, so that a percentile such as p95 can be worked out.
- **AC-003-04**: **Given** the same operation was called for two different projects, **When** the metrics are read, **Then** both calls are counted under one path that contains neither project's id.
- **AC-003-05**: **Given** a request fails because of an unexpected error on the server, **When** the metrics are read, **Then** the request is counted with a server error status, under its operation if it reached one.

---

### User Story 2 - See how many projects are created (Priority: P2)

An operator wants to see whether people actually use TaskFlow, not only whether it is running.

**Why this priority**: It is the first number about use rather than technology. The API numbers are useful without it.

**Independent Test**: Read the number, create a project, and confirm that it went up by one. Try to create a second project with the same name and confirm that it did not change.

**Acceptance Scenarios**:

- **AC-003-06**: **Given** the backend is running, **When** a project is created, **Then** the number of projects created goes up by one.
- **AC-003-07**: **Given** the backend is running, **When** a request to create a project is rejected or the project cannot be saved, **Then** the number of projects created does not change.
- **AC-003-08**: **Given** a project exists, **When** it is edited or deleted, **Then** the number of projects created does not change.
- **AC-003-09**: **Given** the backend has just started, **When** the metrics are read before any project is created, **Then** the number of projects created is shown as 0 and not left out.

---

### User Story 3 - See what the backend itself uses (Priority: P3)

An operator wants to see the backend's memory, garbage collection, threads and uptime, to tell a problem in the program apart from a rise in use.

**Why this priority**: It helps to explain a problem that the first story reveals, but does not reveal one that users notice.

**Independent Test**: Read the metrics of a backend that has just started and confirm that all four are there.

**Acceptance Scenarios**:

- **AC-003-10**: **Given** the backend is running, **When** the metrics are read, **Then** they include its memory use, garbage collection, number of threads and uptime.

---

### Edge Cases

- **AC-003-11**: **Given** other applications will publish metrics too, **When** the metrics are read, **Then** every one of them carries the label `application` with the value `taskflow-backend`.
- **AC-003-12**: **Given** a project was created with a name and a description, **When** the metrics are read, **Then** neither text appears in them.
- **AC-003-13**: **Given** the backend is running, **When** someone asks it for other internal information, such as its settings, **Then** it is not available. Only the metrics and the existing health checks are.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The backend MUST publish its metrics at `/actuator/prometheus`, in the format Prometheus reads, without a login. (AC-003-01)
- **FR-002**: The backend MUST count every API request by method, path and response status, including requests that are rejected or fail. Requests that end before they reach an operation, such as those without a valid login, MUST be counted by method and status only. (AC-003-02, AC-003-05)
- **FR-003**: The backend MUST publish the spread of response times for each API operation, in enough detail to work out percentiles. (AC-003-03)
- **FR-004**: Metrics MUST NOT contain project ids, names or descriptions. This keeps users' content out of the monitoring system, and keeps the amount of metrics the same however many projects exist. (AC-003-04, AC-003-12)
- **FR-005**: The backend MUST publish the number of projects created since it started, counting only those that were saved. (AC-003-06, AC-003-07, AC-003-08, AC-003-09)
- **FR-006**: The backend MUST publish its memory use, garbage collection, number of threads and uptime. (AC-003-10)
- **FR-007**: Every metric MUST carry the label `application` with the value `taskflow-backend`. (AC-003-11)
- **FR-008**: Apart from the metrics and the existing health checks, the backend MUST NOT make internal information available. (AC-003-13)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: From the metrics alone, an operator can state the request rate, the 95th percentile response time and the error rate of every API operation.
- **SC-002**: The metrics can be read in under 1 second, in at least 95% of attempts.
- **SC-003**: While the metrics are read every 15 seconds, the project list still meets its speed target from feature 001: visible within 1 second, in at least 95% of attempts.
- **SC-004**: After any mix of successful and failed attempts to create projects, the number of projects created has gone up by exactly the number of successful ones.

## Assumptions

- **Numbers start again from zero when the backend restarts**, and each running copy of the backend publishes its own. The monitoring system handles both, so nothing is saved in the database.
- **Metrics are not reachable at the app's public address.** The frontend passes on only `/api/` requests, so this is already the case and needs no change. The quickstart checks it.
- **No login protects the metrics inside the cluster.** Feature 004 must keep them readable by the monitoring system when it adds login.
- **Health checks are counted as requests too**, under their own paths, so dashboards and alerts can leave them out.

### Out of Scope

- Dashboards, alerts, and installing Prometheus and Grafana. These are tooling and get a `task` issue of their own.
- The number of tasks created, which belongs to feature 002.
- Metrics from the frontend, the database server or the notification service.
- Collecting logs and tracing requests between services.
