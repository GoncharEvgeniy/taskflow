# TaskFlow
Monorepo: backend/ and notification-service/ (Java 25, Spring Boot 4.2, Maven), frontend/ (React 19, TS, Vite).

## Rules
- Never write code without a spec in specs/<feature>/ and an approved plan.
- Exception: issues labelled bug or task (fixes, CI, tooling) need an issue and a failing test, not a spec.
- Backend: package-by-feature (project/, task/, auth/), DTOs as records, no entities in controllers.
- Every DB change is a new Flyway migration; never edit an applied one.
- Tests first for services; integration tests use Testcontainers.

## Commands
- Dev machine: Windows 11. Claude Code runs commands in Git Bash: use forward slashes and ./mvnw.cmd; no sudo/apt.
- Backend tests: cd backend && ./mvnw.cmd verify
- Frontend: cd frontend && npm run lint && npm test
- Local stack: docker compose -f deploy/docker/docker-compose.yml up --build
