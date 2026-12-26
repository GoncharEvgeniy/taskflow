# Quickstart: Checking the Projects Feature

Use this after implementation to confirm that the feature works end to end. The API is described in [projects-api.yaml](./contracts/projects-api.yaml) and the rules in [data-model.md](./data-model.md).

## Prerequisites

- Java 25 and Node 26
- Docker Desktop, running (the integration tests and the local stack need it)

Commands are for Git Bash, from the repository root.

## 1. Automated checks

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test && npm run build)
```

**Expected**: everything passes, including the integration tests against PostgreSQL 18. `npm run build` also runs the type check.

## 2. Start the app

```bash
cp deploy/docker/.env.example deploy/docker/.env
```

Set your own local password in `deploy/docker/.env`; git ignores that file. Then:

```bash
docker compose -f deploy/docker/docker-compose.yml up --build
```

| Address | Expected |
|---------|----------|
| <http://localhost:3000> | The project page |
| <http://localhost:8080/swagger-ui.html> | Four project operations that match the contract |
| <http://localhost:8080/actuator/health/readiness> | Status `UP` |

## 3. Walk through in a browser

Start with an empty database and sign in as alice (see the [quickstart of feature 004](../004-auth/quickstart.md)).

| Step | Expected | Criteria |
|------|----------|----------|
| Open the app | "Create your first project" prompt | AC-001-01 |
| Create "Website" with a description | It appears first in the list | AC-001-03 |
| Create " website " | "Name is already in use" beside the name | AC-001-08 |
| Create a project with a description of five lines | Two lines and "Show more"; expanding shows all five | AC-001-29 |
| Narrow the window until a short description wraps past two lines | "Show more" appears | AC-001-29, AC-001-30 |
| Change only a description, then reload | New description, same name and position | AC-001-25 |
| Delete a project, then cancel | Nothing changes | AC-001-18 |
| Delete it in one tab, then edit it in another | "This project no longer exists", and it leaves the list | AC-001-21 |
| Stop the backend and reload | Error with a retry button, not the empty prompt | AC-001-23 |
| Restart the backend and retry | The list returns | AC-001-23 |

## 4. Checks that need a person

- **Keyboard (SC-005)**: repeat create, edit and delete without a mouse. Focus is always visible, Escape closes a dialog, and focus returns to the button that opened it.
- **Speed (SC-002, SC-003)**: with 100 projects, reload the page 20 times and save 20 changes, with nothing else running. At least 19 of each finish within 1 second, measured in the browser's network and performance tools.
- **First use (SC-001)**: someone new to the app creates a project in under 30 seconds without help.
- **Contrast**: use the browser's accessibility tools on the list, form, error messages and delete dialog. Normal text is at least 4.5:1 and large text at least 3:1.

## 5. Configuration check

Start the backend without each of `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` in turn, then the frontend container without `BACKEND_URL`. **Expected**: each stops at startup with a message naming the missing setting.

## Clean up

This deletes the local database:

```bash
docker compose -f deploy/docker/docker-compose.yml down -v
```
