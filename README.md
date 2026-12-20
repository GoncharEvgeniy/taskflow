# TaskFlow

A small task tracker built spec-first with Claude Code and GitHub Spec Kit:
Spring Boot 4 backend, React frontend, PostgreSQL, Docker, Kubernetes, GitHub Actions.

- specs/: one folder per feature (spec, plan, tasks)
- backend/, frontend/, notification-service/: the apps
- deploy/: Docker Compose, Kubernetes and monitoring files

## Run

You need Docker. Copy `deploy/docker/.env.example` to `deploy/docker/.env` and set a password in it. Then, from the repository root:

```bash
docker compose -f deploy/docker/docker-compose.yml up --build
```

Open <http://localhost:3000>.

## Test

You need Java 25, Node 26 and Docker running. The commands are for Git Bash on Windows, from the repository root; on Linux or macOS use `./mvnw`.

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test)
```

After an API change, run `./mvnw.cmd verify` in backend/, then `npm run gen:api` in frontend/.

For a full walkthrough of the app, see the [projects quickstart](specs/001-projects/quickstart.md).
