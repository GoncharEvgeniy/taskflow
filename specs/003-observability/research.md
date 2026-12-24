# Research: Observability

**Date**: 2026-12-24 | **Plan**: [plan.md](./plan.md)

The settings, the counter and the test design were tried in a throwaway copy of the backend on this date, and all its tests passed. Nothing has been tried in the cluster.

## 1. Publishing the metrics

- **Decision**: Add `micrometer-registry-prometheus` and expose the `prometheus` endpoint of Actuator.
- **Rationale**: Actuator is already there for the health checks, and it already measures requests, the JVM and the connection pool. The dependency only publishes those measurements in the Prometheus format.
- **Alternatives considered**:
  - Sending metrics out with OpenTelemetry: needs a collector to receive them, which nothing else here needs yet.
  - The Prometheus Java client on its own: we would have to measure requests and the JVM ourselves.

## 2. What is exposed

- **Decision**: `management.endpoints.web.exposure.include: health,prometheus`.
- **Rationale**: Setting this list replaces the default, so `health` must be named again or the Kubernetes probes would fail. Everything not listed stays unavailable (AC-003-13).
- **Alternatives considered**:
  - `*`: would publish settings and memory dumps.
  - A separate management port: hides the metrics from the public, but nginx already forwards only `/api/`, and the probes would have to move too.

## 3. Response times

- **Decision**: Turn on the histogram for `http.server.requests`.
- **Rationale**: Buckets from several backend copies can be added together and then turned into p95. This costs about 70 lines for each combination of operation and status, which is small with four operations.
- **Alternatives considered**: Percentiles worked out in the backend. They are smaller, but percentiles of separate copies cannot be combined.

## 4. The `application` label

- **Decision**: `management.metrics.tags.application: taskflow-backend`.
- **Rationale**: It adds the label to every metric, the JVM ones included (AC-003-11). The JVM dashboard planned for the monitoring issue also selects by this label.
- **Alternatives considered**: Adding the label in Prometheus. It would then depend on each cluster's setup and could not be tested here.

## 5. Counting created projects

- **Decision**: A counter named `taskflow.project.creations`, published as `taskflow_project_creations_total`. `ProjectService.create` increases it after the save returns.
- **Rationale**:
  - The save writes to the database and commits before it returns, so a rejected or failed project is never counted (AC-003-07).
  - The counter is registered when the service starts, so it shows 0 before the first project (AC-003-09).
- **Name**: The obvious `taskflow.projects.created` does not work. Prometheus reserves the ending `_created`, so Micrometer drops it and publishes `taskflow_projects_total`, which reads like the number of projects that exist.
- **For later**: If `create` ever becomes part of a larger transaction, the counter must move to after that transaction commits.
- **Alternatives considered**:
  - Counting `POST` requests with status 201: gives the same number today, but ties it to the API's shape.
  - Counting rows in the database: shows how many projects exist, not how many were created.

## 6. Test design

- **Decision**: `MetricsIT` compares numbers before and after, and deletes its projects after each test. For AC-003-05 it makes `CurrentUser` fail through a Mockito spy.
- **Rationale**: Spring reuses one application and one database for test classes with the same setup. In the trial, a first version that left a project behind made a test in `ProjectApiIT` fail.
- **Cost**: The spy changes the setup, so `MetricsIT` starts its own application and PostgreSQL container.
- **Alternatives considered**:
  - `@DirtiesContext`: hides the dependency between tests instead of removing it, and is slower.
  - Causing the error by stopping the database: slow, because each request then waits for a connection.
- **Note**: No extra test dependency is needed. The endpoint is available in `@SpringBootTest` as it is.

## 7. Access

- **Decision**: No login and no change to nginx.
- **Rationale**: nginx forwards only `/api/`, so `/actuator/prometheus` at the public address returns the app's page and not the metrics. Inside the cluster, Prometheus reads each backend pod directly.
- **For feature 004**: The security rules must allow `/actuator/prometheus` and the health checks without a token.
