# Quickstart: Checking the Login Feature

Use this after implementation to confirm that the feature works end to end. Settings, users and answers are in [login.md](./contracts/login.md).

## Prerequisites

- Java 25 and Node 26
- Docker Desktop, running
- `deploy/docker/.env` with the three passwords from `.env.example`

Commands are for Git Bash, from the repository root.

## 1. Automated checks

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test && npm run build && sh image.test.sh)
for o in local prod; do kubectl kustomize deploy/k8s/overlays/$o > /dev/null && echo "$o ok"; done
```

**Expected**: everything passes, including `KeycloakIT`, which starts a real Keycloak, and `image.test.sh`, which starts the frontend image.

## 2. Start the app

To check AC-004-28, create two projects with the version before this feature first, and keep the database volume.

```bash
docker compose -f deploy/docker/docker-compose.yml up --build -d
```

## 3. Walk through in a browser

| Step | Expected | Criteria |
|------|----------|----------|
| Open <http://localhost:3000> | The Keycloak login page, no projects before it | AC-004-01 |
| Sign in as alice | The project list, the username and "Sign out" | AC-004-02, 03, 26 |
| Look at the list | The two older projects, unchanged | AC-004-28 |
| Reload | Still signed in | AC-004-05 |
| Leave the page open for 10 minutes, then create a project | It is saved without a new sign-in | AC-004-06 |
| Open a second tab, then sign out in the first | The second tab hides the projects at once and offers "Sign in again" | AC-004-13, 29 |
| Open the app again | It asks for a username and password | AC-004-14 |
| Press the browser's Back button on the login page | Not "Signing you in…" for ever: either the login page again, or "You could not be signed in" with "Try again" | AC-004-20 |
| Sign in as bob | "Create your first project", nothing of alice's | AC-004-04, 07, 15 |
| Create a project with the name of one of alice's | It is created | AC-004-08 |

## 4. When something is wrong

Sign in as alice first.

| Step | Expected | Criteria |
|------|----------|----------|
| In the Keycloak console at <http://localhost:8180>, sign alice out of all sessions. Open the create form, type a name, wait 5 minutes and save | "Please sign in again" in the form, and the name is still there. After closing the form, the page offers "Sign in again" | AC-004-16, 17 |
| Choose "Sign in again" and sign in | The project list | AC-004-18 |
| Recreate Keycloak with the command below, wait until it answers, and choose "Sign out" | The login page, no error page | AC-004-13 |
| Sign in again as alice | The same projects | AC-004-24 |
| Stop Keycloak, restart the backend and then the frontend, and reload the page within 5 minutes | "Something went wrong", and no claim that the session has ended | AC-004-22 |
| With Keycloak still stopped, choose "Sign out" | The projects are gone, and the page says that you may still be signed in on the login server | AC-004-30 |
| With Keycloak still stopped, open the app in a private window | "You could not be signed in" with "Try again", and no reloading by itself | AC-004-19 |
| Start Keycloak again, wait until it answers, and choose "Try signing out again" in the first window | The login page, which asks for a username and password | AC-004-14, 30 |

```bash
docker compose -f deploy/docker/docker-compose.yml up -d --force-recreate keycloak
```

```bash
docker compose -f deploy/docker/docker-compose.yml stop keycloak
docker compose -f deploy/docker/docker-compose.yml restart backend
docker compose -f deploy/docker/docker-compose.yml restart frontend
```

The frontend is restarted too, because nginx looks up the backend's address only when it starts, and the address can change here.

```bash
docker compose -f deploy/docker/docker-compose.yml start keycloak
```

## 5. Without a login

| Command | Expected | Criteria |
|---------|----------|----------|
| `curl -si localhost:3000/api/v1/projects` | 401, `application/problem+json` | AC-004-10 |
| `curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/actuator/prometheus` | 200 | AC-004-23 |
| `curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/actuator/health/readiness` | 200 | AC-004-23 |

## 6. Checks that need a person

- **Keyboard (SC-005)**: sign out, sign in again and try again without a mouse. Focus is always visible.
- **Time to sign in (SC-001)**: from opening the app to the project list in under 30 seconds.
- **Speed (SC-002)**: repeat the speed check for the list from the [projects quickstart](../001-projects/quickstart.md) as a signed-in user with 100 projects.
- **Contrast**: check the new header and messages with the browser's accessibility tools.

## 7. Configuration check

Start the backend without `OIDC_ISSUER` and then without `OIDC_JWKS`, the frontend container without `OIDC_AUTHORITY`, and Compose without `TEST_USER_PASSWORD`. **Expected**: each stops with a message naming the missing setting.

## 8. On the Kubernetes cluster

Create the Secret `keycloak-secrets` as the README describes **before** merging. After the release is approved and `minikube tunnel` is running:

| Step | Expected | Criteria |
|------|----------|----------|
| Open <http://taskflow.localhost> and sign in as alice | The project list with the older projects | AC-004-26, 28 |
| `kubectl -n taskflow rollout restart deploy/keycloak`, wait until it is ready, then sign in again | The same projects | AC-004-24 |
| Look at the backend target in Prometheus | `UP` | AC-004-23 |

## Clean up

```bash
docker compose -f deploy/docker/docker-compose.yml down
```

This keeps the local database. Adding `-v` deletes it.
