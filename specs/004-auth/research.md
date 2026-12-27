# Research: Login

**Date**: 2026-12-26 | **Plan**: [plan.md](./plan.md)

Versions were checked on Maven Central, the npm registry and Quay on this date. The security rules, the login screen and the manifests were tried in a throwaway copy, and what they showed is noted below. These have **not** been tried yet: Keycloak with our realm file, the migration, the user lookup in PostgreSQL, and a login in a real browser.

## 1. Login server

- **Decision**: Keycloak 26.8 in development mode (`start-dev --import-realm`), in Compose and on the Kubernetes cluster.
- **Rationale**: The spec names Keycloak. Development mode needs no database, certificate or build step.
- **Limit**: Accounts, sessions and signing keys live inside the container. A new container starts again from the realm file, so users must sign in again. Their projects stay, because their ids are fixed (section 3).
- **Alternatives considered**:
  - Keycloak with its own PostgreSQL database: survives restarts, but the database has to be created by hand, because the Postgres pod already has data and skips its setup scripts. Worth doing when real accounts exist.
  - Spring Authorization Server or a login form of our own: we would have to store passwords, which FR-014 rules out.

## 2. Realm file

- **Decision**: One hand-written file, `deploy/k8s/base/keycloak/taskflow-realm.json`, with one public client and two users. Compose mounts the same folder.
- **Rationale**: Kustomize refuses files outside its own folder; the trial confirmed this for `deploy/docker/`. A hand-written file has about 40 lines that can be reviewed, while an export has thousands.
- **Passwords**: The file contains `${TEST_USER_PASSWORD}`, which Keycloak replaces from the environment. If the variable were missing, the text itself could become the password. So Compose stops without it, and the Deployment names each Secret key, which keeps the pod from starting if one is missing.
- **Characters in the password**: Keycloak inserts it before it reads the file as JSON, so a `"` stops the start and a `\` can change the password. `.env.example` says so. The README's command for Kubernetes creates one without them.
- **Redirect addresses**: The exact addresses of the app, without wildcards: ports 5173 and 3000 on `localhost`, and `taskflow.localhost`.
- **Web origins**: The same three addresses. The browser calls Keycloak from the app's page to get and renew tokens, and blocks the answer if Keycloak does not allow that page. A test client is not a browser and would not notice, so `KeycloakIT` checks the header for it.
- **Users need an email and a full name**, otherwise Keycloak asks for them at the first sign-in.
- **Full scope allowed** is off for our client. By default, Keycloak would put all roles of a user into its tokens. We use no roles, and Keycloak 26.8 warns that the default is deprecated.
- **After a change to the file**, the container must be recreated. Keycloak skips a realm that already exists.
- **Left out**: the role `user` and the client `k6`. No requirement needs them.

## 3. Recognising users

- **Decision**: Store the token's `sub` claim in a new column, `app_user.subject`. `CurrentUser.id()` looks it up and adds a row the first time. `ProjectService` does not change.
- **Rationale**: `sub` never changes, while a username can. `ProjectService` already limits every query to `CurrentUser.id()`, so ownership and the 404 answer need no new code.
- **First request twice at once**: The insert uses `on conflict do nothing` and then reads again, so both requests get the same row.
- **Older projects (FR-017)**: The migration gives user 1 the `sub` that alice has in the realm file. The projects themselves are not touched.
- **Fixed ids**: alice and bob have fixed ids in the realm file. Otherwise a new Keycloak container would give them new ones, and their projects would seem to be gone (AC-004-24).
- **Risk**: alice's id is now in two places that must match, and an applied migration cannot be edited. `KeycloakIT` signs in as alice with the real realm file and fails if the result is not user 1.
- **Alternatives considered**:
  - Storing `sub` as the project's owner: changes the type of a column, an index and a foreign key for no gain.
  - Passing the user from the controllers to the service: changes every method and its tests for the same result.

## 4. Checking tokens

- **Decision**: Spring Security's resource server, through `spring-boot-starter-security-oauth2-resource-server`. `OIDC_ISSUER` and `OIDC_JWKS` are required settings, checked at startup with the existing ones.
- **Why two addresses**: The issuer must be the address the browser uses, because Keycloak writes it into every token. The keys are fetched inside the Docker or cluster network, where that address does not work.
- **Startup**: With both set, the backend does not contact Keycloak until the first token arrives, so the two can start in any order.
- **Audience**: The realm file puts `taskflow-api` into the access tokens of our client, and the backend refuses tokens without it. Otherwise, a token for any other app of the realm would open TaskFlow too.
- **No user in the token**: The tokens of Keycloak's own client `admin-cli` have no `sub`, and alice and bob can get one with their password. Spring accepts such a token, and all its owners would share one row in `app_user`. An extra check refuses it.
- **Open without a token**: health checks, metrics, and the API documentation. Spring Security also adds `/.well-known/oauth-protected-resource`, which only describes how to send a token. Everything else needs one. nginx forwards only `/api/`, so none of these is reachable at the app's public address.
- **No server sessions and no CSRF protection**: the API uses no cookies.
- **Tests**: Every Spring test that loads web security fails if `OIDC_JWKS` is not set. `src/test/resources/config/application.yaml` sets both to an unused address. The startup tests load only the packaged file, so they still notice a missing setting.

## 5. Errors

- **Decision**: Every failure goes through `ApiExceptionHandler`, which gains a handler for 401. `SecurityConfig` passes it the errors that Spring Security finds before a request reaches a controller.
- **401**: Spring's own answer has no body, so the frontend would show its general message. Ours says "Please sign in again." and keeps the standard `WWW-Authenticate` header. We write that header ourselves, because Spring's adds a link to the backend's internal address.
- **Keys cannot be fetched (AC-004-22)**: Spring throws this error out of the security filter, and the caller gets Spring Boot's own 500 format. We set the filter's failure handler, so it becomes a 500 in the usual problem format. The trial confirmed it.
- **Error pages stay open**: Without this, an address that Spring rejects, such as `//projects`, answers 401 instead of 400. The trial showed both.
- **OpenAPI**: The annotation on the new handler documents 401 on all four operations. The frontend types are generated again. A bearer scheme is declared, so that Swagger UI can send a token. `OpenApiIT` does not compare security settings yet, so it gains that check.

## 6. Effect on the metrics of feature 003

- **Finding**: A request refused with 401 is counted under the path `UNKNOWN`, not under its operation, and so is a 500 because a token could not be checked. Spring Security ends both before Spring knows which operation they were for. In feature 003, FR-002, AC-003-02 and AC-003-05 say that every request is counted by path or under its operation.
- **Decision**: Correct those three and `contracts/metrics.md`: requests that end before they reach an operation, such as those without a valid login, are counted by method and status under `UNKNOWN`.
- **Older quickstarts**: The one of feature 003 expects 404 for `/actuator/env`. Without a token the answer is now 401, which hides it just as well. The one of feature 001 needs a sign-in first.
- **Rationale**: Anyone can send such requests with any address. Counting them by address would let a stranger create unlimited metrics. The error alert still works, because it counts every path except `/actuator`.
- **Alternatives considered**: Checking the login after the operation is known. This gives up Spring Security's filter, and a new operation would be open until someone remembers to protect it.

## 7. Login in the frontend

- **Decision**: `oidc-client-ts` 3.5 and `react-oidc-context` 3.3, with the authorization code flow and PKCE.
- **Rationale**: They handle the redirect, the token exchange and the renewal, which are easy to get wrong. The React package accepts React 19.
- **Position**: `RequireLogin` wraps `App` from outside. Inside the router, the redirect from `/` to `/projects` removes the login code from the address before the library reads it. The trial confirmed this. It also leaves the existing `App` tests unchanged.
- **Token for the API**: `http.ts` asks for the stored token before every request, because it is renewed every few minutes. If it has already expired, for example after the computer was asleep, it is renewed before the request is sent. The limit of 10 seconds from AC-001-24 includes this.
- **Time limits**: The library waits for the login server without a limit, so `userManager.ts` sets 10 seconds for each of its requests.
- **Alternatives considered**:
  - `keycloak-js`: works only with Keycloak and has no React support of its own.
  - A backend that keeps the tokens and gives the browser a cookie: safer against injected scripts, but adds sessions, CSRF protection and shared storage for several backend copies. Too much for this project.

## 8. Address of the login server

- **Decision**: The frontend loads `/config.json` at startup. nginx answers it from the environment variable `OIDC_AUTHORITY`, and the container stops if that is not set. `frontend/public/config.json` serves development.
- **Rationale**: One image has to work in every environment, and a build variable would fix the address in the image.
- **If it cannot be loaded**: the same message as when the login server is down, with "Try again".
- **Test**: `frontend/image.test.sh` builds the image and starts it with and without the setting. CI runs it, because the constitution asks for a test of the startup check too. The nginx rule and the check were tried in a container and work.

## 9. Where the browser keeps the login

- **Decision**: `localStorage`.
- **Rationale**: Signing out has to reach every tab within 1 second (AC-004-29). The browser tells all other tabs when `localStorage` changes, so no message channel of our own is needed. A closed tab that is opened again finds nothing.
- **Rule**: A tab belongs to the user it shows. When the stored login changes and is gone or belongs to someone else, the tab hides everything and offers "Sign in again". When it is the same user, the tab goes on with the new token.
- **Renewal in several tabs**: Every tab renews with the same refresh token. Keycloak allows that as long as its setting "Revoke Refresh Token" stays off, which is the default.
- **Renewal during a sign-out**: The library stores the answer to a renewal whenever it arrives, which would undo a sign-out that happened meanwhile. `userManager.ts` therefore keeps an answer only if the same user is still signed in, in the same session.
- **Back button**: A page that the browser brings back from memory has missed the changes. `RequireLogin` checks the stored login again when that happens.
- **Cost**: The login outlives closing the browser, until Keycloak's session ends. People on a shared computer must sign out.
- **Alternatives considered**: `sessionStorage`, the library's default. It ends with the tab, but each tab has its own copy. It would need a message channel, and a tab reopened within a few minutes of signing out would still show the projects.

## 10. When the session ends

- **Decision**: The message "Your session has ended" with "Sign in again" appears when Keycloak refuses a renewal or the API answers 401. If Keycloak cannot be reached during a renewal, nothing is shown, because the session may still be fine (AC-004-22). The page stays as it is, so entered text is kept. Only a signed-out user who opens the app is redirected, and once per page load. Someone who comes back from the login page with the Back button sees "You could not be signed in" and can try again.
- **The message goes away** when a renewal succeeds. Otherwise a 401 just before a renewal would leave a false message on the page.
- **Rationale**: If every 401 led to the login page, one wrong setting would send the browser round in circles, because Keycloak signs the user in again without asking.
- **Tried**: a refused renewal, an unreachable login server during a renewal, a 401 while saving a form, signing out in another tab, and another user signing in there. None of them redirected. Text in an open form was still there after the token had expired. The library reports a refusal and a failed connection as the same kind of error, so `RequireLogin` has to tell them apart. Only `invalid_grant` is a refusal; Keycloak's own server errors have other codes.
- **Leaving for the login page**: The library remembers Keycloak's addresses, so it would also leave the app when Keycloak is down. `userManager.ts` asks Keycloak first, and the page says if that fails (FR-011).

### Signing out while the login server is down

- **Decision**: The app first forgets the login, which also reaches the other tabs. Then it asks Keycloak for its keys, and only then goes there to sign out. If Keycloak does not answer, the page says that the user may still be signed in there and offers to try again (AC-004-30).
- **Rationale**: The library alone would try to sign the user in again, or leave the app for an address that does not answer. Meanwhile the Keycloak session can survive, so the next person might get in without a password.
- **Keycloak was set up again**: Its keys are new, and it answers an ID token signed with an old one with an error page that has no way back. In that case the app leaves the ID token out.
- **Trying again** needs the ID token, so the page keeps it in memory. Without it, Keycloak asks for confirmation if there is still a session. After a reload it is gone, and the app opens as for any signed-out user.
- **Tried**: signing out with and without an answer from the login server, and trying again.

## 11. Tests with a real Keycloak

- **Decision**: One integration test, `KeycloakIT`, starts Keycloak in Testcontainers with our realm file. It signs in as alice and bob the way a browser does, calls the API with the tokens, and signs out.
- **Rationale**: The constitution asks for a test for every criterion, and several depend on the realm file. All other tests make their own tokens and never notice a mistake in it.
- **Cost**: A second large image in CI and perhaps half a minute. No new dependency, because the general container class of Testcontainers is already there.
- **Alternatives considered**: Browser tests with Playwright. They come with feature 007.

## 12. Kubernetes

- **Decision**: `keycloak.yaml` in the base, with a Deployment, a Service and an Ingress for `keycloak.localhost`. The realm file becomes a generated ConfigMap, so a change to it restarts Keycloak.
- **One copy, replaced and not rolled**: two copies would have different signing keys.
- **Memory**: 1 GiB limit. Keycloak's documentation asks for at least 750 MB.
- **Prod overlay**: It gets its own addresses so that it does not point at `localhost`. It is still not ready for real use: it would run Keycloak in development mode with test users, and the realm file does not list its address. Nothing deploys it today.
- **Order of a release**: The Secret must exist before the merge, because Argo CD applies the manifests at once. The new images follow after the approval. Until then the old version runs with settings it ignores.
- **Going back**: The old version still works with the new database, because user 1 is still there. It has no login, so everyone would see alice's projects.
