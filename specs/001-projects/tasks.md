---

description: "Task list for feature 001, Projects"
---

# Tasks: Projects

**Input**: Design documents from `specs/001-projects/`

**Prerequisites**: [plan.md](./plan.md), [spec.md](./spec.md), [research.md](./research.md), [data-model.md](./data-model.md), [contracts/projects-api.yaml](./contracts/projects-api.yaml)

**Tests**: Required, and written first. Each test task comes directly before the task that makes it pass.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can start alongside other work, because it uses different files and needs no unfinished task apart from the earlier phases
- **[Story]**: The user story the task belongs to (US1, US2, US3)

## Test-First Rule

For each pair of tasks:

1. Write the test, run it and see it fail because the behaviour is missing. In Java, a compile error caused by a class that does not exist yet counts as failing.
2. Write only enough code to make it pass, then run the tests again.

If a new test passes straight away, find out why before going on. Name each test after the criterion it covers, for example `AC-001-05: blank name is rejected`.

## Path Conventions

- Backend code: `backend/src/main/java/com/taskflow/`; tests: `backend/src/test/java/com/taskflow/`
- Backend unit tests end in `Test`; tests that need Docker end in `IT`
- Frontend code and its tests: `frontend/src/`

---

## Phase 1: Setup

**Purpose**: Two empty apps that build, and a local database

- [X] T001 [P] Create the Maven project in `backend/pom.xml` with the Maven wrapper (`backend/mvnw`, `backend/mvnw.cmd`, `backend/.mvn/`) and `backend/src/main/java/com/taskflow/TaskFlowApplication.java`, using the versions and starters in research.md section 1; run `*Test` with Surefire and `*IT` with Failsafe during `verify`
- [X] T002 [P] Create the Vite app in `frontend/package.json`, `frontend/package-lock.json`, `frontend/vite.config.ts`, `frontend/tsconfig.json`, `frontend/eslint.config.js`, `frontend/index.html` and `frontend/src/test/setup.ts`, using the versions in research.md section 2; add `dev`, `build` (with type check), `lint` and `test` (single run, not watch) scripts, forward `/api` to `http://localhost:8080` in development, and add a `showModal()` stand-in to the test setup only if jsdom lacks it
- [X] T003 [P] Create `deploy/docker/docker-compose.yml` with a `postgres:18` service and its volume at `/var/lib/postgresql`, and `deploy/docker/.env.example` with placeholders only; Compose must stop with a clear message if the password is not set

**Checkpoint**: `./mvnw.cmd verify` in `backend/` and `npm run lint && npm run build` in `frontend/` succeed

---

## Phase 2: Foundational

**Purpose**: Database schema, configuration and error handling that every story needs

**⚠️ CRITICAL**: No user story work starts until this phase is complete

- [X] T004 Create the shared Testcontainers setup with `postgres:18` and `@ServiceConnection` in `backend/src/test/java/com/taskflow/PostgresTestConfiguration.java`
- [X] T005 Write failing tests in `backend/src/test/java/com/taskflow/ApplicationIT.java`: the migration creates the default user with id 1 and the next user gets id 2; the name index rejects "website" when the same owner has "Website" and accepts it for another owner, also with non-English letters (AC-001-08); liveness and readiness report `UP`; startup fails with a message naming the setting when any one of `DB_URL`, `DB_USERNAME` or `DB_PASSWORD` is not set
- [X] T006 Make T005 pass with the required-settings check in `backend/src/main/java/com/taskflow/TaskFlowApplication.java`, `backend/src/main/resources/application.yaml` (research.md section 12; Hibernate only validates the schema) and `backend/src/main/resources/db/migration/V1__create_app_user_and_project.sql`, following `app_user.id`, `project.id`, `project.owner_id`, `project.name`, `project.description` and `project.created_at`, each as defined in `data-model.md`
- [X] T007 [P] Write failing tests in `backend/src/test/java/com/taskflow/common/ApiExceptionHandlerTest.java`, using a small test controller without a Spring context: invalid fields give 400 with an `errors` list; malformed JSON and a non-numeric id give 400; an unexpected exception gives 500 with no internal details (AC-001-24)
- [X] T008 Make T007 pass in `backend/src/main/java/com/taskflow/common/ApiExceptionHandler.java`, using the `Problem` schema in contracts/projects-api.yaml and logging unexpected errors
- [X] T049 Generate `frontend/src/api/types.ts` from the running backend by running `npx -y openapi-typescript@7.13.0 http://localhost:8080/v3/api-docs -o src/api/types.ts` in `frontend/` (research.md section 13). Needs T002 and T042. It has no test of its own, because it contains only types; check that `npm run build` passes and that it has the `ProjectRequest`, `ProjectResponse` and `Problem` schemas
- [X] T009 [P] Write failing tests in `frontend/src/api/http.test.ts`: JSON and empty 204 responses are returned; a problem response becomes an `ApiError` with status, message and field errors; a network failure or a non-JSON error becomes an `ApiError` with a general message (AC-001-23, AC-001-24)
- [X] T010 Make T009 pass in `frontend/src/api/http.ts`, using the generated `Problem` type from T049

**Checkpoint**: The backend starts against PostgreSQL, and both sides handle errors in one format

---

## Phase 3: User Story 1 - Create and see projects (Priority: P1) 🎯 MVP

**Goal**: A user sees their projects, or a prompt to create the first one, and can create more

**Independent Test**: Start with no projects, create one from the prompt, and confirm it is still listed after a reload

### Backend

- [X] T011 [P] [US1] Write failing tests in `backend/src/test/java/com/taskflow/project/ProjectRequestTest.java` for the rules that create and edit share: a blank name is rejected (AC-001-05, AC-001-12); names of 1 and 100 characters are accepted (AC-001-06); 101 characters are rejected (AC-001-07, AC-001-12); a name of 100 emoji is accepted and 101 is rejected (AC-001-06, AC-001-07); the name is trimmed before it is checked (AC-001-08); non-breaking spaces and tabs around a name are trimmed, and a name of only those is rejected (AC-001-05, AC-001-08); a description of 1,000 characters is accepted and 1,001 is rejected (AC-001-09, AC-001-27); a blank description becomes null (AC-001-04, AC-001-26); NUL characters are rejected
- [X] T012 [US1] Make T011 pass in `backend/src/main/java/com/taskflow/project/ProjectRequest.java`, applying the cleaning, rules and messages for `project.name` as defined in `data-model.md` and `project.description` as defined in `data-model.md`
- [X] T013 [P] [US1] Write failing tests in `backend/src/test/java/com/taskflow/project/ProjectRepositoryIT.java`: only the owner's projects are listed, newest first, with ties ordered by id (AC-001-02); a duplicate name is refused on insert (AC-001-08) and on update (AC-001-13); a project can change only the case of its own name (AC-001-14); a deleted project's name can be used again (AC-001-20)
- [X] T014 [US1] Make T013 pass in `backend/src/main/java/com/taskflow/project/Project.java` and `backend/src/main/java/com/taskflow/project/ProjectRepository.java`, mapping `project.id`, `project.owner_id`, `project.name`, `project.description` and `project.created_at`, each as defined in `data-model.md`
- [X] T015 [US1] Write failing Mockito tests in `backend/src/test/java/com/taskflow/project/ProjectServiceTest.java`: listing uses the current user's id (AC-001-02); creating saves the owner, name, description and creation time (AC-001-03); a violation of the name index becomes `ProjectNameTakenException` (AC-001-08); any other database error is not reported as a taken name (AC-001-24)
- [X] T016 [US1] Make T015 pass with list and create in `backend/src/main/java/com/taskflow/project/ProjectService.java`, adding `backend/src/main/java/com/taskflow/user/CurrentUser.java` and `backend/src/main/java/com/taskflow/project/ProjectNameTakenException.java` (research.md sections 3 and 7)
- [X] T017 [US1] Write failing API tests for `GET` and `POST /api/v1/projects` in `backend/src/test/java/com/taskflow/project/ProjectApiIT.java`: an empty list, then newest first (AC-001-02); create with and without a description gives 201 and a `Location` header (AC-001-03, AC-001-04); invalid names give 400 (AC-001-05, AC-001-07); limits are accepted (AC-001-06); a taken name gives 409 with a `name` error (AC-001-08); a long description gives 400 (AC-001-09); a created project is returned by a later request (AC-001-10); two simultaneous creates give one 201 and one 409 (AC-001-22)
- [X] T018 [US1] Make T017 pass in `backend/src/main/java/com/taskflow/project/ProjectController.java` and `backend/src/main/java/com/taskflow/project/ProjectResponse.java`, and map `ProjectNameTakenException` to 409 in `backend/src/main/java/com/taskflow/common/ApiExceptionHandler.java`

### Frontend

- [X] T019 [P] [US1] Write failing tests in `frontend/src/projects/ProjectDescription.test.tsx`, supplying element heights because jsdom has no layout: text over two lines has "Show more" and "Show less" that work by keyboard (AC-001-29); short text has neither, and a resize updates this (AC-001-30); `<b>text</b>` appears as typed (AC-001-31)
- [X] T020 [US1] Make T019 pass in `frontend/src/projects/ProjectDescription.tsx` and `frontend/src/projects/ProjectDescription.css` (research.md section 10)
- [X] T021 [P] [US1] Write failing tests in `frontend/src/projects/ProjectForm.test.tsx` for create: a description is optional (AC-001-04); blank and 101-character names show errors linked to the name field and send nothing (AC-001-05, AC-001-07); 1 and 100 characters are sent (AC-001-06); a name of 100 emoji is accepted and 101 is rejected (AC-001-06, AC-001-07); non-breaking spaces and tabs around a name are trimmed, and a name of only those is rejected (AC-001-05, AC-001-08); a 409 shows "Name is already in use" beside the name (AC-001-08); a 1,001-character description shows an error linked to its field (AC-001-09); an unexpected failure shows a message and keeps the text (AC-001-24); submitting twice while the first request is running sends only one (AC-001-03)
- [X] T022 [US1] Make T021 pass in `frontend/src/projects/ProjectForm.tsx`, applying the same cleaning, rules and messages for `project.name` as defined in `data-model.md` and `project.description` as defined in `data-model.md`; prevent a second submit while one is running
- [ ] T023 [US1] Write failing tests in `frontend/src/projects/ProjectsPage.test.tsx`, replacing `fetch`: an empty list shows "Create your first project", which opens the form (AC-001-01); a loading message shows until the list arrives, without the prompt (AC-001-32); projects show in the order received, without the prompt (AC-001-02); a created project appears first (AC-001-03); a fresh page load shows saved projects (AC-001-10); a failed load shows an error and a working retry button, not the prompt (AC-001-23); opening `/` in the full `App` leads to the project list at `/projects` (AC-001-01)
- [ ] T024 [US1] Make T023 pass in `frontend/src/projects/projectsApi.ts` (list and create, using the generated types from T049), `frontend/src/projects/ProjectsPage.tsx`, `frontend/src/App.tsx`, `frontend/src/main.tsx` and `frontend/src/index.css`, following research.md sections 9 and 11, with `/` leading to `/projects`, visible focus and AA contrast

**Checkpoint**: User Story 1 works in the browser and all tests pass. This is the MVP.

---

## Phase 4: User Story 2 - Rename a project and edit its description (Priority: P2)

**Goal**: A user can correct or update a project's name and description

**Independent Test**: With one project, change only its name, then only its description, and confirm after each reload that the other value is unchanged

### Backend

- [X] T025 [P] [US2] Add failing update tests to `backend/src/test/java/com/taskflow/project/ProjectServiceTest.java`: a new name keeps the owner and creation time (AC-001-11); a violation of the name index becomes `ProjectNameTakenException` (AC-001-13); a missing project or another owner's project gives `ProjectNotFoundException` (AC-001-21); the description can be changed (AC-001-25) or removed (AC-001-26)
- [X] T026 [US2] Make T025 pass with update in `backend/src/main/java/com/taskflow/project/ProjectService.java` and `backend/src/main/java/com/taskflow/project/ProjectNotFoundException.java`
- [X] T027 [US2] Add failing API tests for `PUT /api/v1/projects/{id}` to `backend/src/test/java/com/taskflow/project/ProjectApiIT.java`: rename keeps the description and list position (AC-001-11); invalid names give 400 and change nothing (AC-001-12); a taken name gives 409 (AC-001-13); changing only the case works (AC-001-14); a deleted project gives 404 (AC-001-21); changing only the description keeps the name and position (AC-001-25); clearing the description works (AC-001-26); a long description gives 400 and changes nothing (AC-001-27); the second of two saves wins (AC-001-28)
- [X] T028 [US2] Make T027 pass with the update operation in `backend/src/main/java/com/taskflow/project/ProjectController.java`, and map `ProjectNotFoundException` to 404 in `backend/src/main/java/com/taskflow/common/ApiExceptionHandler.java`

### Frontend

- [ ] T029 [P] [US2] Add failing edit tests to `frontend/src/projects/ProjectForm.test.tsx`: it opens with the current values, and cancel sends nothing (AC-001-15); invalid names show errors (AC-001-12); a 409 shows "Name is already in use" (AC-001-13); clearing the description sends none (AC-001-26); a long description shows an error (AC-001-27); an unexpected failure keeps the text (AC-001-24)
- [ ] T030 [US2] Make T029 pass by adding edit mode to `frontend/src/projects/ProjectForm.tsx`
- [ ] T031 [US2] Add failing edit tests to `frontend/src/projects/ProjectsPage.test.tsx`: each project has an edit button whose accessible name includes the project name (AC-001-11); the list shows a new name (AC-001-11) and a new description (AC-001-25) in the same position; cancel leaves the list unchanged (AC-001-15); a 404 shows "This project no longer exists" and removes it from the list (AC-001-21); an unexpected failure does not change the list (AC-001-24)
- [ ] T032 [US2] Make T031 pass with update in `frontend/src/projects/projectsApi.ts` and an edit button for each project in `frontend/src/projects/ProjectsPage.tsx`, whose accessible name includes the project name

**Checkpoint**: User Stories 1 and 2 work and all tests pass

---

## Phase 5: User Story 3 - Delete a project (Priority: P3)

**Goal**: A user can permanently delete a project after confirming

**Independent Test**: With two projects, delete one and confirm that only the other remains after a reload; then start another delete, cancel it, and confirm nothing changed

### Backend

- [X] T033 [P] [US3] Add failing delete tests to `backend/src/test/java/com/taskflow/project/ProjectServiceTest.java`: the owner's project is deleted (AC-001-17); a missing project or another owner's project gives `ProjectNotFoundException` and deletes nothing (AC-001-21)
- [X] T034 [US3] Make T033 pass with delete in `backend/src/main/java/com/taskflow/project/ProjectService.java`
- [X] T035 [US3] Add failing API tests for `DELETE /api/v1/projects/{id}` to `backend/src/test/java/com/taskflow/project/ProjectApiIT.java`: 204, with other projects unchanged (AC-001-17); the name can be used again (AC-001-20); a second delete gives 404 (AC-001-21)
- [X] T036 [US3] Make T035 pass with the delete operation in `backend/src/main/java/com/taskflow/project/ProjectController.java`

### Frontend

- [ ] T037 [P] [US3] Write failing tests in `frontend/src/projects/DeleteProjectDialog.test.tsx`: it names the project, says the project and all its tasks will be permanently deleted, and deletes nothing on opening (AC-001-16); confirm deletes once, even if clicked twice (AC-001-17); cancel and Escape delete nothing (AC-001-18); a failure shows a message and keeps the dialog open (AC-001-24)
- [ ] T038 [US3] Make T037 pass in `frontend/src/projects/DeleteProjectDialog.tsx`
- [ ] T039 [US3] Add failing delete tests to `frontend/src/projects/ProjectsPage.test.tsx`: each project has a delete button whose accessible name includes the project name (AC-001-16); a confirmed delete removes only that project (AC-001-17); cancel changes nothing (AC-001-18); deleting the last project shows "Create your first project" (AC-001-19); a 404 shows "This project no longer exists" and removes it from the list (AC-001-21)
- [ ] T040 [US3] Make T039 pass with delete in `frontend/src/projects/projectsApi.ts` and a delete button for each project in `frontend/src/projects/ProjectsPage.tsx`, whose accessible name includes the project name

**Checkpoint**: All three user stories work and all tests pass

---

## Phase 6: Polish and Local Stack

**Purpose**: API documentation, container images and final checks

- [X] T041 [P] Write failing tests in `backend/src/test/java/com/taskflow/OpenApiIT.java`: the generated document has the four operations in contracts/projects-api.yaml, with the same status codes and the same request, response and problem schemas
- [X] T042 Make T041 pass by adding only the missing OpenAPI annotations in `backend/src/main/java/com/taskflow/project/ProjectController.java`, `backend/src/main/java/com/taskflow/project/ProjectRequest.java`, `backend/src/main/java/com/taskflow/project/ProjectResponse.java` and `backend/src/main/java/com/taskflow/common/ApiExceptionHandler.java`, which may hold a small nested record describing the `Problem` schema
- [ ] T043 [P] Create `backend/Dockerfile` and `backend/.dockerignore`: a multi-stage build with `eclipse-temurin:25-jdk` and `eclipse-temurin:25-jre`, running as a non-root user
- [ ] T044 [P] Create `frontend/Dockerfile`, `frontend/.dockerignore` and `frontend/nginx.conf.template`: a multi-stage build with `node:26` and `nginxinc/nginx-unprivileged:stable`, serving the app for every page address and forwarding `/api` to `BACKEND_URL`, with an executable `frontend/docker-entrypoint.d/05-check-env.sh` that stops the container with a clear message if it is not set
- [ ] T045 Add the backend and frontend to `deploy/docker/docker-compose.yml`, with the app on port 3000 and the backend on port 8080, starting the backend only once PostgreSQL is healthy; pass `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` to the backend and `BACKEND_URL` to the frontend, with the password coming only from `.env`
- [ ] T046 [P] Add how to run and test the apps to `README.md`, linking to `specs/001-projects/quickstart.md`
- [ ] T047 Run the automated checks in section 1 of `specs/001-projects/quickstart.md` and fix any failure
- [ ] T048 Run sections 2 to 5 of `specs/001-projects/quickstart.md`, and report the results of the speed (SC-002, SC-003), keyboard (SC-005), contrast and first-use (SC-001) checks in the pull request, naming any that were not done

---

## Dependencies and Execution Order

### Phases

```text
Setup (T001-T003) → Foundational (T004-T010, T049) → US1 (T011-T024) → US2 (T025-T032) → US3 (T033-T040) → Polish (T041-T048)
```

- **US1** needs only the foundation.
- **US2 and US3** each need US1, because they extend its service, controller and page. They do not need each other's behaviour, but they change the same files, so do them one after the other. If US3 goes first, it must also create `ProjectNotFoundException` and its 404 mapping from T026 and T028.
- **Polish** needs all three stories. T043 and T044 could start after Setup.

### Within a Story

- Every test task comes before its implementation task, and tasks are done in number order within a track.
- The backend and frontend tracks can run side by side, because the contract is fixed and the frontend tests replace `fetch`.
- In US1, T015 needs T012 and T014; T023 needs T020 and T022.

### Parallel Opportunities

| Phase | Can run side by side |
|-------|----------------------|
| Setup | T001, T002, T003 |
| Foundational | T004 to T006; T007 and T008; T049, T009 and T010 |
| US1 | T011 and T012; T013 and T014; T019 and T020; T021 and T022 |
| US2 | T025 to T028; T029 to T032 |
| US3 | T033 to T036; T037 to T040 |
| Polish | T041 and T042; T043; T044; T046 |

Items separated by semicolons can run at the same time; the tasks inside each item run in order.

### Parallel Example: User Story 1

```text
Track A: T011 → T012   request validation
Track B: T013 → T014   entity and repository
Track C: T019 → T020   project description
Track D: T021 → T022   project form

After A and B: T015 → T016 → T017 → T018
After C and D: T023 → T024
```

---

## Implementation Strategy

1. **MVP**: finish Setup, Foundational and User Story 1 (T001 to T024). Stop and check that a user can create and see projects.
2. **Add User Story 2**, then check it on its own.
3. **Add User Story 3**, then check it on its own.
4. **Finish** with Polish. The specs and code ship in one pull request, as the constitution requires.

Commit after each test and implementation pair, so that every commit passes its tests.

## Notes

- T049 was added on 2026-12-20, after the backend tasks were done. It keeps the next free number so that the task numbers in earlier commits stay correct.
- Docker must be running for every `IT` test, so from T005 onwards.
- FR-012 (deleting a project deletes its tasks) has no task here. Feature 002 builds and tests it.
