# Research: Projects

**Date**: 2026-12-19 | **Plan**: [plan.md](./plan.md)

Versions were checked on Maven Central, the npm registry and Docker Hub on this date. Nothing has been built with them yet.

## 1. Backend versions

- **Decision**: Spring Boot 4.2.1 and springdoc-openapi 3.3.0 (`springdoc-openapi-starter-webmvc-ui`). Spring Boot manages the rest, including Flyway 12.11, Hibernate 7.4, JUnit 6.1 and Testcontainers 2.0.5.
- **Rationale**: These are the latest stable releases, and springdoc 3.3.0 is itself built on Spring Boot 4.2.0.
- **Notes for implementation**:
  - "JUnit 5" in the request becomes JUnit 6.1, the version Spring Boot 4.2 manages. It uses the same `org.junit.jupiter` API.
  - "Spring Web" is `spring-boot-starter-webmvc`. Flyway needs `spring-boot-starter-flyway` plus `flyway-database-postgresql`.
  - Testcontainers 2 names its modules `testcontainers-postgresql` and `testcontainers-junit-jupiter`.
  - Test annotations moved packages: `@AutoConfigureMockMvc` is in `org.springframework.boot.webmvc.test.autoconfigure`, and `@DataJpaTest` is in `org.springframework.boot.data.jpa.test.autoconfigure`.
- **Alternatives considered**: Overriding JUnit to version 5, rejected because it works against Spring Boot's tested set.

## 2. Frontend versions

- **Decision**: React 19.3, Vite 8, Vitest 5, TanStack Query 5, React Router 8, **TypeScript 6.0.3** and **ESLint 9.39**, on Node 26.
- **Rationale**: TypeScript and ESLint are deliberately not the latest. `typescript-eslint` 8.76 supports TypeScript only below 6.1, and `eslint-plugin-jsx-a11y` 6.10 supports ESLint only up to 9.
- **Alternatives considered**: TypeScript 7.1 and ESLint 10, rejected because we would lose typed linting and the accessibility rules that support Principle VI.

## 3. Unique names

- **Decision**: A unique index on owner and `casefold(lower(name COLLATE pg_c_utf8))`. The service saves and flushes, then turns a violation of that named index into "name already in use".
- **Rationale**: Only the database can guarantee one winner when two requests arrive together (AC-001-22). Using it as the only check leaves one code path instead of two. The `pg_c_utf8` collation, built into PostgreSQL, gives the same result whatever locale the server runs with, including for non-English letters.
- **Simultaneous renames**: An update first locks the owner's `app_user` row, so updates of one owner's projects run one after the other. Otherwise, two projects renamed to each other's names at the same time would wait for each other, and PostgreSQL would cancel one with a deadlock error instead of "already in use".
- **Alternatives considered**:
  - Checking in the service first: needs the index anyway, so it adds a query and a second path.
  - A separate lower-case column: more data to keep in step.
  - `lower()` or `casefold()` alone: `lower()` keeps "ΟΔΟΣ" and "οδος" apart, and `casefold()` keeps "İstanbul" and "istanbul" apart. Together they match both.
  - Retrying an update after a deadlock: PostgreSQL takes a second to detect one, and the retry needs a clean Hibernate session.
  - The `citext` extension: needs an extension installed and depends on the server locale.

## 4. Trimming and length limits

- **Decision**: `ProjectRequest` trims the name and turns a blank description into "none" when it is created, so validation sees the cleaned values. The form applies the same rules before sending. Inputs do not use `maxlength`.
- **Rationale**: Trimming before validation is what FR-002 asks for. `maxlength` would silently cut pasted text instead of showing the error that AC-001-07 and AC-001-09 require.
- **Counting**: Both sides count code points, as PostgreSQL does: `@CodePointLength` in Java and `[...text].length` in JavaScript. `@Size` and `.length` would count most emoji as two.
- **Trimming**: Both sides remove `[\t-\r\p{Z}\u200B\u2060\uFEFF]` from each end, and use the same rule to decide whether a description is blank. The built-in `strip()` and `trim()` differ on non-breaking spaces.
- **Invisible names**: A name of only whitespace and format characters (`\p{Cf}`) counts as empty. Inside other text those characters stay, because emoji and some scripts need them.
- **Characters that cannot be stored**: PostgreSQL cannot store the NUL character, and its driver would silently turn half of an emoji (an unpaired surrogate) into "?". A name or description containing either is rejected as invalid (400).

## 5. API shape

- **Decision**: `GET`, `POST`, `PUT` and `DELETE` on `/api/v1/projects`. `PUT` always sends both the name and the description. The list is a plain JSON array.
- **Rationale**: Sending both fields gives exactly the chosen "last save wins" behaviour (AC-001-28). It also avoids the question `PATCH` raises of whether a missing description means "keep" or "remove".
- **Alternatives considered**: `PATCH`, rejected for that reason. A paged response, rejected in the spec's clarifications.

## 6. Errors

- **Decision**: Use Spring's `ProblemDetail` (RFC 9457, `application/problem+json`) with an extra `errors` list of `field` and `message`. 400 for invalid input, 404 for a missing project, 409 for a taken name, 500 with a generic message. Unexpected errors are logged on the server.
- **Rationale**: It is built in, standard, and lets the form show each error beside its field.
- **Alternatives considered**: A custom error record, rejected because it repeats what Spring provides.

## 7. Default user

- **Decision**: The first migration creates an `app_user` table and inserts user 1. `CurrentUser` returns that id, and the service passes it to every query.
- **Rationale**: Ownership is real from the start, so feature 004 changes only how the current user is found. A project owned by someone else is already reported as not found.
- **Alternatives considered**: Projects without an owner, rejected because it breaks FR-010 and needs a data migration later.

## 8. Deleting tasks with a project (FR-012)

- **Decision**: Nothing is built now. Feature 002 should add its foreign key to `project` with `ON DELETE CASCADE`.
- **Rationale**: One delete statement then removes the project and its tasks together, or neither.

## 9. Frontend state and forms

- **Decision**: TanStack Query loads the list and refetches it after each change. Forms use React state. There are no optimistic updates. A failed change also refetches the list, because the server may know more than the page does. A 404 on edit or delete shows a message.
- **Rationale**: The list changes only after the server confirms, which is what AC-001-24 requires.
- **Retries**: Automatic retries are turned off, so a failed load shows the error and its retry button at once.
- **Timeout**: A request without an answer fails after 10 seconds, so that a hung save does not keep its dialog locked.
- **Alternatives considered**: A form library, rejected for two fields. A mocking library for tests, rejected because replacing `fetch` is enough for four calls.

## 10. Long descriptions

- **Decision**: CSS limits the text to two lines and keeps line breaks. The component compares the text's full height with its visible height, and again on resize, to decide whether to show "Show more". React shows the text as typed, never as HTML.
- **Rationale**: Whether text takes more than two lines depends on the screen width, so counting characters would be wrong.

## 11. Dialogs

- **Decision**: Use the native `<dialog>` element for the create/edit form and the delete confirmation.
- **Rationale**: The browser handles keyboard focus and the Escape key.
- **Risk to check**: jsdom may not support `showModal()`. If so, the test setup adds a small stand-in, and the quickstart checks the real behaviour in a browser.
- **Alternatives considered**: `window.confirm`, rejected because it cannot show a failed delete or a pending state.

## 12. Local stack and configuration

- **Decision**: Docker Compose runs `postgres:18`, the backend and the frontend. Nginx serves the frontend and forwards `/api` to the backend; Vite does the same in development.
- **Rationale**: The browser sees one address, so no CORS setup is needed. `CLAUDE.md` already names this Compose file.
- **Details**:
  - The PostgreSQL 18 image stores data in a versioned folder, so the volume must be mounted at `/var/lib/postgresql`, not `/var/lib/postgresql/data`.
  - The backend reads `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`. `TaskFlowApplication` stops the startup if one is missing or blank, because Spring Boot otherwise keeps an unresolved `${...}` as literal text. The frontend container checks in an entrypoint script that `BACKEND_URL` is set and has no path. Compose reads the password from a git-ignored `.env`.
  - Actuator provides the liveness and readiness endpoints.

## 13. Frontend API types

Added 2026-12-20.

- **Decision**: Generate `frontend/src/api/types.ts` from the running backend's `/v3/api-docs` with openapi-typescript 7.13.0, and commit the file. Run the tool with `npx` at that exact version instead of adding it to `package.json`.
- **Rationale**: Nothing would check hand-written types against the backend. With generated types, a changed field fails the type check once the file is regenerated. `OpenApiIT` already keeps the backend's document equal to the contract.
- **Why not installed**: openapi-typescript 7.13.0 accepts only TypeScript 5, so npm refuses to install it next to TypeScript 6.0.
- **Limit**: Until CI checks it, the file must be regenerated by hand after every API change.
- **Alternatives considered**:
  - Hand-written types in `projectsApi.ts`: simpler for four operations, but they can drift unnoticed.
  - Generating from `contracts/projects-api.yaml`: needs no running backend, but that file covers only this feature.
