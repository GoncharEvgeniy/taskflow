# Quickstart: Checking the Observability Feature

Use this after implementation to confirm that the feature works end to end. The metric names are in [metrics.md](./contracts/metrics.md).

## Prerequisites

- Java 25
- Docker Desktop, running
- `deploy/docker/.env` with a password, as in the [README](../../README.md)

Commands are for Git Bash, from the repository root.

## 1. Automated checks

```bash
(cd backend && ./mvnw.cmd verify)
```

**Expected**: everything passes, including `MetricsIT` and the tests of feature 001.

## 2. Start the app

```bash
docker compose -f deploy/docker/docker-compose.yml up --build -d
```

## 3. Walk through

| Step | Expected | Criteria |
|------|----------|----------|
| `curl -s localhost:8080/actuator/prometheus \| grep creations` | `taskflow_project_creations_total` is 0 | AC-003-09 |
| Create a project at <http://localhost:3000>, then run the command again | It is 1 | AC-003-06 |
| Create one with the same name, then run the command again | It is still 1 | AC-003-07 |
| `curl -s localhost:8080/actuator/prometheus \| grep requests_seconds_count` | `POST` lines with status 201 and 409 | AC-003-02 |
| `curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/actuator/env` | 401, because it needs a login | AC-003-13 |
| `curl -s localhost:3000/actuator/prometheus \| grep -c jvm_` | 0: the public address returns the app's page, not the metrics | Assumption in the spec |

## 4. Speed

**SC-002**: read the metrics 20 times. At least 19 finish in under 1 second.

```bash
for i in $(seq 20); do curl -s -o /dev/null -w '%{time_total}\n' localhost:8080/actuator/prometheus; done
```

**SC-003**: leave this running in another terminal and repeat the speed check for the list from the [projects quickstart](../001-projects/quickstart.md), with 100 projects. At least 19 of 20 reloads finish within 1 second.

```bash
while true; do curl -s -o /dev/null localhost:8080/actuator/prometheus; sleep 15; done
```

## Clean up

```bash
docker compose -f deploy/docker/docker-compose.yml down
```

This keeps the local database. Adding `-v` deletes it.
