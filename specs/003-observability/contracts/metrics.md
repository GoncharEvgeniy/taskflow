# Contract: Backend Metrics

**Plan**: [../plan.md](../plan.md)

Dashboards and alerts depend on the names and labels below, so changing one is a breaking change. The backend publishes more metrics than these, but nothing should rely on the others without adding them here.

## Reading them

| | |
|---|---|
| Request | `GET /actuator/prometheus` |
| Login | None |
| Response | 200, Prometheus text format |
| Reachable from | Inside the cluster, and the developer's own machine. Not from the app's public address. |

Every metric has the label `application="taskflow-backend"`.

## API requests

| Metric | Type | Meaning |
|--------|------|---------|
| `http_server_requests_seconds_count` | Counter | Requests handled |
| `http_server_requests_seconds_sum` | Counter | Their total time in seconds |
| `http_server_requests_seconds_bucket` | Histogram | Requests that finished within `le` seconds |

| Label | Example | Rule |
|-------|---------|------|
| `method` | `PUT` | |
| `uri` | `/api/v1/projects/{id}` | The path pattern, never a real id. `UNKNOWN` for a request that ended before it reached an operation, such as one without a valid login |
| `status` | `200` | The response status; server errors start with 5 |

Health checks and reads of the metrics are counted too, under paths that start with `/actuator`. Leave them out of API numbers with `uri!~"/actuator.*"`.

## Projects

| Metric | Type | Meaning |
|--------|------|---------|
| `taskflow_project_creations_total` | Counter | Projects saved since this backend started; 0 before the first one |

It has no labels besides `application`.

## The backend itself

| Metric | Type | Meaning |
|--------|------|---------|
| `jvm_memory_used_bytes` | Gauge | Memory in use, by `area` and `id` |
| `jvm_gc_pause_seconds_count`, `jvm_gc_pause_seconds_sum` | Counter | Garbage collection pauses; missing until the first pause |
| `jvm_gc_memory_allocated_bytes_total` | Counter | Memory allocated between collections |
| `jvm_threads_live_threads` | Gauge | Threads running |
| `process_uptime_seconds` | Gauge | Time since the backend started |

## Example

```text
http_server_requests_seconds_count{application="taskflow-backend",error="none",exception="none",method="POST",outcome="SUCCESS",status="201",uri="/api/v1/projects"} 1
taskflow_project_creations_total{application="taskflow-backend"} 1.0
```
