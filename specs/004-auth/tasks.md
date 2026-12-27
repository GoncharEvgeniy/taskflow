---

description: "Task list for feature 004, Login"
---

# Tasks: Login

**Input**: Design documents from `specs/004-auth/`

**Prerequisites**: [plan.md](./plan.md), [spec.md](./spec.md), [research.md](./research.md), [data-model.md](./data-model.md), [contracts/login.md](./contracts/login.md)

**Tests**: Required, and written first. Each group of test tasks comes directly before the task that makes it pass.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can start alongside other work, because it uses different files and needs no unfinished task apart from the earlier phases
- **[Story]**: The user story the task belongs to (US1, US2, US3)
- **(You)**: Needs the person running the project, because it involves their passwords, their cluster or a decision

## Test-First Rule

Write the tests, run them and see them fail because the behaviour is missing. Then write only enough to make them pass. A compile error caused by a class or library that does not exist yet counts as failing. If a new test passes straight away, find out why before going on. Name each test after the criterion it covers, for example `AC-004-10: a call without a token gives 401`.

No password is written into a test. Tests that need one make it up when they run.

## Path Conventions

- Backend code: `backend/src/main/java/com/taskflow/`; tests: `backend/src/test/java/com/taskflow/`
- Backend unit tests end in `Test`; tests that need Docker end in `IT`
- Frontend code and its tests: `frontend/src/`

---

## Phase 1: Setup - The login server

**Purpose**: A Keycloak that knows alice and bob. This comes first because it has not been tried yet.

- [X] T001 (You) Allow the three story issues to be created on GitHub (US1 is issue 20, US2 is 21, US3 is 22), one for each user story in `specs/004-auth/spec.md`, in the format of `.github/ISSUE_TEMPLATE/story.yml` and with their criteria. The edge cases go to the story they belong to. Every pull request has to close an issue
- [X] T002 (You) Before anything changes, start the current version with `deploy/docker/docker-compose.yml` and make sure it has at least two projects. Note their names, descriptions and order, and keep the database volume. T039 needs them (AC-004-28)
- [X] T003 Write a failing test in `backend/src/test/java/com/taskflow/auth/KeycloakIT.java`, without a Spring context: start `quay.io/keycloak/keycloak:26.8` in Testcontainers with `deploy/k8s/base/keycloak/taskflow-realm.json` and a generated `TEST_USER_PASSWORD`; sign in as alice and as bob the way a browser does, with the authorization code flow and PKCE; each gets a token whose `sub` is the id in contracts/login.md, without being asked for anything but username and password (AC-004-02, AC-004-26); the ID token carries the username (AC-004-03); a token request with the app's address as `Origin` is allowed by the answer's CORS header, as a browser requires (AC-004-02)
- [X] T004 Make T003 pass with `deploy/k8s/base/keycloak/taskflow-realm.json` (research.md section 2, contracts/login.md). **Stop here if Keycloak does not keep the fixed ids**: the plan for alice's projects would have to change
- [X] T005 Add the `keycloak` service and the three `OIDC_` settings to `deploy/docker/docker-compose.yml`, and the two new passwords to `deploy/docker/.env.example` (contracts/login.md). Check that Compose stops without either password, and that `http://localhost:8180/realms/taskflow/.well-known/openid-configuration` names the same address as `OIDC_ISSUER`. Needs both passwords in your own `deploy/docker/.env` first (You)
- [X] T006 [P] Add `oidc-client-ts` 3.5 and `react-oidc-context` 3.3 to `frontend/package.json` and `frontend/package-lock.json`

**Checkpoint**: alice and bob can sign in to Keycloak, and the app still works as before

---

## Phase 2: Foundational - The API checks tokens

**Purpose**: Both sides of the app need an API that accepts tokens. Adding Spring Security also closes the API at once, so the 401 and 500 answers of User Story 2 are part of this phase.

**⚠️ CRITICAL**: No user story work starts until this phase is complete

- [X] T007 [P] Write failing tests in `backend/src/test/java/com/taskflow/auth/SecurityIT.java`, on a real port, with tokens signed by the test and keys served by the test: all four project operations give 401 in the problem format with a `WWW-Authenticate` header when there is no token (AC-004-10), and when it has expired, was altered or names another issuer (AC-004-11), and change nothing; a valid token is accepted; if the keys cannot be fetched, the answer is 500 in the problem format (AC-004-22); health checks, metrics and `/v3/api-docs` need no token (AC-004-23); `//projects` gives 400; no answer sets a cookie
- [X] T008 [P] Add failing tests to `backend/src/test/java/com/taskflow/common/ApiExceptionHandlerTest.java`: an authentication error becomes 401 with "Please sign in again." (AC-004-10); an `AuthenticationServiceException` becomes the general 500 (AC-004-22)
- [X] T009 [P] Add the 401 answer and the bearer scheme to all four operations in `specs/001-projects/contracts/projects-api.yaml`. Let `backend/src/test/java/com/taskflow/OpenApiIT.java` also compare which login each operation needs, and see it fail for both reasons
- [X] T010 [P] Add failing tests to `backend/src/test/java/com/taskflow/ApplicationIT.java`: startup fails with a message naming `OIDC_ISSUER` or `OIDC_JWKS` when it is missing or blank
- [X] T011 [P] Correct FR-002, AC-003-02 and AC-003-05 in `specs/003-observability/spec.md` and the `uri` label in `specs/003-observability/contracts/metrics.md`: requests that end before they reach an operation are counted under `UNKNOWN` (research.md section 6). Add a failing test for a 401 to `backend/src/test/java/com/taskflow/MetricsIT.java`. Also correct `specs/003-observability/quickstart.md` (401 instead of 404 for `/actuator/env`) and `specs/001-projects/quickstart.md` (sign in first)
- [X] T012 Make T007 to T011 pass with the two starters in `backend/pom.xml`, `backend/src/main/java/com/taskflow/auth/SecurityConfig.java`, `backend/src/main/java/com/taskflow/common/ApiExceptionHandler.java`, `backend/src/main/java/com/taskflow/TaskFlowApplication.java` and `backend/src/main/resources/application.yaml` (research.md sections 4 and 5). So that the existing tests keep passing, add `backend/src/test/resources/config/application.yaml` with unused addresses, and `backend/src/test/java/com/taskflow/SignedInAsAlice.java`. Import the latter in all four MockMvc tests, so that they still share one application, and read health checks and metrics there without a token
- [X] T013 Generate `frontend/src/api/types.ts` again with `npm run gen:api` in `frontend/`, after `./mvnw.cmd verify` in `backend/`. It has no test of its own; CI fails if it is out of date

**Checkpoint**: `./mvnw.cmd verify` passes. The frontend cannot load projects until Phase 3 is done

---

## Phase 3: User Story 1 - Sign in (Priority: P1) 🎯 MVP

**Goal**: A user signs in on the login page, lands on their projects, sees their username and stays signed in

**Independent Test**: Open the app while signed out, sign in as alice, and see the project list with the username "alice". Reload, and alice is still signed in

### Backend

- [X] T014 [P] [US1] Write failing tests in `backend/src/test/java/com/taskflow/MigrationIT.java`: on a database at version 2 with projects, `V3` gives user 1 alice's id from contracts/login.md and leaves every project as it was (AC-004-28); `app_user.subject` follows its rules in data-model.md
- [X] T015 [P] [US1] Write failing tests in `backend/src/test/java/com/taskflow/user/CurrentUserIT.java`: alice's token gives user 1 and adds no row (AC-004-28); an unknown `sub` gets a new row, and the same one next time (AC-004-04); two first requests at once get the same row; after a token with a username and an email address, `app_user` holds only `id` and `subject` (AC-004-25)
- [X] T016 [US1] Add failing tests to `backend/src/test/java/com/taskflow/auth/KeycloakIT.java`, now with the whole backend using that Keycloak: alice's token lists a project that user 1 already had, although Keycloak was just set up from the file (AC-004-24, AC-004-28); bob's first call gives an empty list (AC-004-04)
- [X] T017 [US1] Make T014 to T016 pass with `backend/src/main/resources/db/migration/V3__add_user_subject.sql`, adding `app_user.subject` as defined in `data-model.md` and leaving `app_user.id` as defined in `data-model.md`, and with the lookup in `backend/src/main/java/com/taskflow/user/CurrentUser.java` (research.md section 3). Give a subject to every user that `ApplicationIT.java`, `project/ProjectApiIT.java` and `project/ProjectRepositoryIT.java` insert. `ProjectService.java` must not change

### Frontend

- [X] T018 [P] [US1] Add failing tests to `frontend/src/api/http.test.ts`: each request carries the token that is current at that moment (AC-004-06), and none if there is none. Change the existing 10-second test so that it waits for the request to start before it cancels it
- [X] T019 [US1] Make T018 pass in `frontend/src/api/http.ts`. The 10 seconds must include the time to get the token
- [X] T020 [P] [US1] Write failing tests in `frontend/src/auth/userManager.test.ts`: the login server's address comes from `/config.json`; a file that cannot be loaded or has no address is an error (AC-004-19); the login is kept in `localStorage`
- [X] T021 [US1] Make T020 pass in `frontend/src/auth/userManager.ts`, with `frontend/public/config.json` for development (research.md sections 7 to 9)
- [X] T022 [US1] Write failing tests in `frontend/src/auth/RequireLogin.test.tsx`: a signed-out user goes to the login page once and sees no projects (AC-004-01); a signed-in user sees the projects, the username and "Sign out", which goes to the login server's sign-out (AC-004-03, AC-004-13); a stored login needs no login page (AC-004-05); a renewal does not interrupt the page (AC-004-06); a request made after the token has expired renews it first (AC-004-06); an unreachable login server and a failed return each show "You could not be signed in" with "Try again", without redirecting by themselves (AC-004-19, AC-004-20); "Sign out" and "Try again" work by keyboard (AC-004-27)
- [X] T023 [US1] Make T022 pass in `frontend/src/auth/RequireLogin.tsx` and `frontend/src/index.css`, with visible focus and AA contrast
- [X] T024 [US1] Write failing tests in `frontend/src/main.test.tsx`: a return with a login code completes the sign-in, shows the project list and removes the code from the address (AC-004-02); if `/config.json` cannot be loaded, the page shows the same message and "Try again" (AC-004-19)
- [X] T025 [US1] Make T024 pass in `frontend/src/main.tsx`, with the login outside `App` (research.md section 7)
- [X] T026 [P] [US1] Write a failing test in `frontend/image.test.sh`, which builds the image and starts it: without `OIDC_AUTHORITY` it stops with a message naming the setting; with it, `/config.json` is JSON with that address and `Cache-Control: no-cache` (contracts/login.md). It must stop its container even if a check fails, and run in Git Bash and on Linux. Run it in the `frontend` job of `.github/workflows/ci.yml`
- [X] T027 [US1] Make T026 pass in `frontend/nginx.conf.template` and `frontend/docker-entrypoint.d/05-check-env.sh`

**Checkpoint**: Signing in works in the browser with the Compose stack, and all tests pass. This is the MVP

---

## Phase 4: User Story 2 - Keep projects private (Priority: P2)

**Goal**: Nobody can see or change another user's projects

**Independent Test**: As alice, create a project. As bob, it is not in the list, and changing or deleting it gives "not found"

This story needs no new production code: `ProjectService` has limited everything to the current user since feature 001, and Phase 2 closed the API. The tests therefore pass straight away. To prove that they work, break `CurrentUser` on purpose, see them fail, and undo that: for T028, return 1 for everyone; for T029, use the id of the token itself instead of `sub`.

- [X] T028 [P] [US2] Add tests to `backend/src/test/java/com/taskflow/project/ProjectApiIT.java`, with tokens for alice and bob: each lists all of their own projects and none of the other's (AC-004-07); both can have a project named "Website" (AC-004-08); bob's change and delete of alice's project give the same 404 as an id that does not exist, and the project is unchanged (AC-004-09)
- [X] T029 [P] [US2] Add a test to `backend/src/test/java/com/taskflow/auth/KeycloakIT.java`: a project that alice creates is listed after a second, separate sign-in (AC-004-12)

**Checkpoint**: User Stories 1 and 2 work, and all tests pass

---

## Phase 5: User Story 3 - Sign out, and notice when a session ends (Priority: P3)

**Goal**: Signing out ends the session everywhere in the browser, and the page says so when a session ends

**Independent Test**: Sign out as alice, open the app again, and it asks for a password. Sign in, end the session on the login server, use the app, and it says that the session has ended and offers "Sign in again"

### Login server

- [X] T030 [P] [US3] Add a failing test to `backend/src/test/java/com/taskflow/auth/KeycloakIT.java`: signing out leads back to the app's address, the refresh token no longer works (AC-004-13), and the next sign-in in the same browser asks for username and password (AC-004-14)
- [X] T031 [US3] Make T030 pass in `deploy/k8s/base/keycloak/taskflow-realm.json`. Nothing had to change: if a client has no rule of its own for signing out, Keycloak allows the addresses for signing in. T030 was seen to fail with `"post.logout.redirect.uris": "-"`, which forbids them all

### Frontend

- [X] T032 [P] [US3] Add failing tests to `frontend/src/api/http.test.ts`: a 401 is reported to the login code (AC-004-16); a 500 is not (AC-004-22)
- [X] T033 [US3] Make T032 pass in `frontend/src/api/http.ts`
- [X] T034 [US3] Add failing tests to `frontend/src/auth/RequireLogin.test.tsx`, following research.md sections 9 and 10:
  - A refused renewal and a 401 each show "Your session has ended" with "Sign in again", and the page does not redirect (AC-004-16), not even when the login is brand new (AC-004-21)
  - A form submitted after the session ended says "Please sign in again." and keeps its text, also after the token has expired (AC-004-17)
  - "Sign in again" goes to the login page (AC-004-18) and works by keyboard (AC-004-27)
  - An unreachable login server during a renewal, and a 500 from the API, do not show the message (AC-004-22)
  - When another tab signs out, projects and entered text are gone within 1 second and the message appears (AC-004-29); the same happens when another user signs in there, and nothing of theirs is shown (AC-004-15)
  - The message disappears when a renewal succeeds (AC-004-06), or when the same user signs in again in another tab
  - "Sign out" while the login server does not answer hides everything, says that the user may still be signed in there, and does not go to the login page. "Try signing out again" works by keyboard, and goes to the login server's sign-out once it answers (AC-004-27, AC-004-30). The other tabs react as for any sign-out
- [X] T035 [US3] Make T034 pass in `frontend/src/auth/RequireLogin.tsx`

**Checkpoint**: All three user stories work, and all tests pass

---

## Phase 6: Polish - Documents, cluster and final checks

- [X] T036 [P] Update `README.md`: the two new passwords in `.env`, signing in as alice or bob, creating the Secret `keycloak-secrets` and reading the passwords from it, that Keycloak restarts mean a new sign-in, that a changed realm file needs a new container, that a rollback removes the login, and that the prod overlay is not ready for real users (research.md sections 1, 2 and 12)
- [X] T037 [P] Create `deploy/k8s/base/keycloak.yaml` and add it, the realm ConfigMap and the `OIDC_` settings to `deploy/k8s/base/kustomization.yaml`, `deploy/k8s/base/config.yaml` and `deploy/k8s/base/frontend.yaml` (research.md section 12, contracts/login.md). Name each Secret key in the Deployment, so that the pod does not start if one is missing
- [X] T038 Give the prod overlay its own login addresses (contracts/login.md) in `deploy/k8s/overlays/prod/kustomization.yaml`, and render both overlays with `kubectl kustomize`
- [X] T039 Run section 1 of `specs/004-auth/quickstart.md`, then sections 2 to 7 with the projects from T002, and fix any failure. Report the results in the pull request, including speed (SC-001, SC-002), name any check that was not done, and let it close the three issues from T001. The passwords in the browser are typed by you (You)
- [X] T040 (You) Release in this order: create `keycloak-secrets` in the cluster, merge, wait until Keycloak is ready, approve the release. Then run section 8 of `specs/004-auth/quickstart.md` (AC-004-26 on the cluster)

---

## Dependencies and Execution Order

```text
Setup (T001-T006) → Foundational (T007-T013) → US1 (T014-T027) → US2 (T028-T029) → US3 (T030-T035) → Polish (T036-T040)
```

- **US2 and US3** need the user lookup from T017. US3 also extends the frontend files of US1. US2 and US3 do not need each other.
- Within a phase, tasks that share a file run in order: `KeycloakIT.java`, `RequireLogin.test.tsx` and `http.ts` each grow over several phases.
- T037 and T038 can be done at any time after T031, the last change to the realm file.
- T039 comes before the pull request, and T040 after its review.

## Parallel Work

- **Setup**: T006 alongside T003 to T005
- **Foundational**: T007 to T011 change separate files
- **US1**: the backend (T014 to T017) alongside the frontend (T018 to T027). Within the frontend, `http.ts` (T018, T019), `userManager.ts` (T020, T021) and the image (T026, T027) alongside each other
- **US2 and US3**: T028 alongside T029; the login server (T030, T031) alongside `http.ts` (T032, T033)
- **Polish**: T036 alongside T037

## Implementation Strategy

1. **Remove the biggest risk first**: T003 and T004 show whether Keycloak works as planned.
2. **MVP**: Phases 1 to 3. Users can sign in, and because of Phase 2 the API is already closed to everyone else.
3. **Add User Story 2**, which proves the privacy, then **User Story 3**.
4. **Finish** with Polish. Everything ships in one pull request, because the old frontend cannot use an API that asks for a token.

## Notes

- Docker must be running for every `IT` test and for `image.test.sh`. The first run downloads the Keycloak image.
- SC-003 is covered by AC-004-07 and 09, SC-004 by AC-004-10 and 11, and SC-005 by AC-004-27.
- Do not merge until the Secret in T040 exists: Argo CD applies the manifests right after the merge.
