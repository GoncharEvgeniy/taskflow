# Feature Specification: Login

**Feature Branch**: `feat/004-auth`

**Created**: 2026-12-26

**Status**: Approved (2026-12-26); amended 2026-12-26 to add AC-004-30

**Input**: User description: "Users log in with Keycloak and see only their own projects. Opening the app while signed out leads to the login page and back. The page shows the username and a Sign out button. API calls without a valid token get 401 in the usual problem format. Another user's project gives 404, not 403. Health checks and metrics stay public. When a session ends, the page says so and offers "Sign in again". Two test users, alice and bob. Out of scope: sign-up, roles, password reset, /me, load-test client. Number criteria AC-004-01 and so on, as Given/When/Then."

In this spec, the **login server** is Keycloak, and the **login page** is the page where it asks for a username and password. A **token** is the proof of a login that the app sends with every API call. The **usual problem format** is the error format the API already uses since feature 001.

## Clarifications

### Session 2026-12-26

- Q: What should happen to the projects that were created before login existed? → A: Give them to the test user alice.
- Q: When a user signs out in one browser tab, what should happen in other tabs where TaskFlow is still open? → A: They react at once: the projects disappear, and the tab says the session has ended and offers "Sign in again". Unsaved text in those tabs is lost.
- Q: What should happen when a user signs out while the login server cannot be reached? → A: The app hides everything of theirs, says that they may still be signed in on the login server, and offers to try signing out again.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Sign in (Priority: P1)

A user opens TaskFlow, signs in on the login page and lands on their projects. The page shows who is signed in. They stay signed in while they work.

**Why this priority**: TaskFlow has to know who the user is before it can keep anyone's projects apart. The other two stories build on this one.

**Independent Test**: Open the app while signed out, sign in as alice, and confirm that the project list appears with the username "alice". Reload and confirm that alice is still signed in.

**Acceptance Scenarios**:

- **AC-004-01**: **Given** the user is signed out, **When** they open the app, **Then** they are taken to the login page without seeing any projects first.
- **AC-004-02**: **Given** the user came to the login page from the app, **When** they sign in, **Then** they are back in the app and see their project list.
- **AC-004-03**: **Given** the user is signed in, **When** they look at the page, **Then** it shows their username and a "Sign out" button.
- **AC-004-04**: **Given** a user has never used TaskFlow before, **When** they sign in for the first time, **Then** they can use it without any setup and see the "Create your first project" prompt.
- **AC-004-05**: **Given** the user is signed in, **When** they reload the page, **Then** they are still signed in and do not see the login page.
- **AC-004-06**: **Given** the user is signed in and their token is about to expire, **When** they keep using the app, **Then** the token is renewed without interrupting them.

---

### User Story 2 - Keep projects private (Priority: P2)

A user sees and changes only their own projects. Nobody else can reach them, neither through the page nor by calling the API directly.

**Why this priority**: This is the reason for having a login. It comes second only because it needs to know who is signed in.

**Independent Test**: As alice, create a project. As bob, confirm that it is not in the list and that changing or deleting it through the API gives "not found". Repeat a call without a token and confirm that it is refused.

**Acceptance Scenarios**:

- **AC-004-07**: **Given** alice and bob each own projects, **When** either of them opens the project list, **Then** they see all of their own projects and none of the other's.
- **AC-004-08**: **Given** alice owns a project named "Website", **When** bob creates a project named "Website", **Then** the project is created.
- **AC-004-09**: **Given** alice owns a project, **When** bob tries to change or delete it through the API, **Then** the answer is the same 404 as for a project that does not exist, and alice's project is unchanged.
- **AC-004-10**: **Given** a call to any project operation of the API has no token, **When** the API receives it, **Then** it answers 401 in the usual problem format, and nothing is shown or changed.
- **AC-004-11**: **Given** a call has a token that has expired, was altered or comes from a different login server, **When** the API receives it, **Then** it answers 401 in the usual problem format, and nothing is shown or changed.
- **AC-004-12**: **Given** alice has created a project, **When** alice signs in from another browser, **Then** that project is listed there too.

---

### User Story 3 - Sign out, and notice when a session ends (Priority: P3)

A user signs out when they are done, for example on a shared computer. If their session ends while the page is open, the page tells them and lets them sign in again.

**Why this priority**: Users can work and their projects are private without it. It matters on shared computers and after long breaks.

**Independent Test**: Sign out as alice, open the app again and confirm that it asks for a password. Sign in, end the session on the login server, use the app, and confirm that the page says the session has ended and offers "Sign in again".

**Acceptance Scenarios**:

- **AC-004-13**: **Given** the user is signed in, **When** they choose "Sign out", **Then** they are signed out of both TaskFlow and the login server, and see the login page.
- **AC-004-14**: **Given** the user has signed out, **When** they open the app again, **Then** they have to enter their username and password.
- **AC-004-15**: **Given** alice has signed out, **When** bob signs in with the same browser, **Then** the page shows bob's username and projects and nothing of alice's.
- **AC-004-16**: **Given** the user's session has ended while the page is open, **When** the app next tries to renew the token or call the API, **Then** the page says that the session has ended and offers "Sign in again", and does not go to the login page by itself.
- **AC-004-17**: **Given** the user is filling in a form and their session has ended without them signing out, **When** they submit it, **Then** they are told to sign in again, and the text they entered stays in the form.
- **AC-004-18**: **Given** the page offers "Sign in again", **When** the user chooses it and signs in, **Then** they are back in the app and see their project list.
- **AC-004-29**: **Given** TaskFlow is open in two tabs of the same browser, **When** the user signs out in one of them, **Then** within 1 second the other tab no longer shows any projects or entered text, says that the session has ended and offers "Sign in again".
- **AC-004-30**: **Given** the login server cannot be reached, **When** the user chooses "Sign out", **Then** the app hides everything of theirs, says that they may still be signed in on the login server, and offers to try signing out again. It does not go to the login page by itself.

---

### Edge Cases

- **AC-004-19**: **Given** the user is signed out and the login server cannot be reached, **When** they open the app, **Then** they see a message that they could not be signed in, with a way to try again.
- **AC-004-20**: **Given** the user returns from the login page but the sign-in did not succeed, **When** the app opens, **Then** they see the same message, with a way to try again.
- **AC-004-21**: **Given** the user has just signed in and the API still refuses their token, for example because of a wrong setting, **When** the app opens, **Then** it tells them and does not send them back to the login page by itself, so they never end up in an endless loop.
- **AC-004-22**: **Given** the API cannot check a token because it cannot reach the login server, **When** it receives a call, **Then** it answers with a server error in the usual problem format and not with 401, and the page does not claim that the session has ended.
- **AC-004-23**: **Given** nobody is signed in, **When** the health checks or the metrics are read, **Then** they are available as before.
- **AC-004-24**: **Given** alice owns projects, **When** the login server is set up again from its saved configuration and alice signs in, **Then** the same projects are listed.
- **AC-004-25**: **Given** a user has signed in, **When** TaskFlow's own database is inspected, **Then** it holds only their permanent id from the login server, and no password, username or email address.
- **AC-004-26**: **Given** TaskFlow was started as the README describes, locally or on the Kubernetes cluster, **When** someone signs in as alice or bob with the password chosen during setup, **Then** it works without creating the user by hand.
- **AC-004-27**: **Given** the user uses only the keyboard, **When** they sign out, sign in again or try again, **Then** they can reach and use every one of these controls and see which one has the focus.
- **AC-004-28**: **Given** projects were created before this feature, **When** the new version has started and alice signs in, **Then** alice sees all of them with the same names, descriptions and order, and bob sees none of them.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The app MUST let users sign in with Keycloak, and MUST NOT show any projects before they have. (AC-004-01, AC-004-02)
- **FR-002**: The page MUST show the username of the signed-in user and a "Sign out" button. (AC-004-03)
- **FR-003**: A user MUST stay signed in when they reload the page and while they keep using the app, until they sign out or their session ends. (AC-004-05, AC-004-06)
- **FR-004**: Every user of the login server MUST be able to use TaskFlow from their first sign-in, without any setup in TaskFlow. (AC-004-04)
- **FR-005**: Every new project MUST belong to the user who creates it, and users MUST be able to see, change and delete only their own. This replaces the default user of FR-010 in feature 001. (AC-004-07, AC-004-08, AC-004-12)
- **FR-006**: The API MUST answer a request for another user's project exactly as if the project did not exist, so that nobody can find out which ids are in use. (AC-004-09)
- **FR-007**: The API MUST refuse every project operation without a valid token, with status 401 in the usual problem format. (AC-004-10, AC-004-11)
- **FR-008**: Signing out MUST end the session on the login server too, MUST take effect in every open tab of that browser at once, and MUST leave nothing of the user's for the next person who uses the browser. If the login server cannot be reached, the app MUST say that the user may still be signed in there. (AC-004-13, AC-004-14, AC-004-15, AC-004-29, AC-004-30)
- **FR-009**: When a session ends while the page is open, the page MUST say so and offer "Sign in again". Unless the user signed out in another tab, it MUST also keep any text they have entered until they choose it. (AC-004-16, AC-004-17, AC-004-18, AC-004-29)
- **FR-010**: The app MUST go to the login page by itself only when it is opened by a signed-out user, and at most once each time. In every other case the user MUST choose to go there. (AC-004-01, AC-004-16, AC-004-19, AC-004-20, AC-004-21, AC-004-30)
- **FR-011**: When a sign-in fails, the app MUST say so and offer a way to try again. (AC-004-19, AC-004-20, AC-004-21)
- **FR-012**: The API MUST report a problem with checking tokens as a server error, and not as an invalid login. (AC-004-22)
- **FR-013**: The health checks and the metrics MUST stay available without a login. (AC-004-23)
- **FR-014**: TaskFlow MUST recognise users by their permanent id from the login server, and MUST NOT store their password, username or email address. (AC-004-24, AC-004-25)
- **FR-015**: Two test users, alice and bob, MUST exist after a normal setup, both locally and on the Kubernetes cluster. Their passwords MUST be chosen by the person who sets it up and MUST NOT be in the repository. (AC-004-26)
- **FR-016**: Signing out, signing in again and trying again MUST work with the keyboard alone. (AC-004-27)
- **FR-017**: Projects created before this feature MUST belong to alice once the new version has started, without any step by hand and without changing anything else about them. (AC-004-28)

### Key Entities

- **User**: A person with an account on the login server. TaskFlow keeps only their permanent id, and the projects they own. The username is shown on the page but not stored. The default user from feature 001 becomes alice.
- **Session**: The time from signing in until the user signs out or the login server ends it.
- **Project**: As in feature 001. Its owner is the user who created it, or alice if it is older than this feature.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A user with an account gets from opening the app to seeing their project list in under 30 seconds, including typing their username and password.
- **SC-002**: For a signed-in user, the project list still meets its speed target from feature 001: visible within 1 second with up to 100 projects, in at least 95% of attempts.
- **SC-003**: With two users, none of the four project operations (list, create, edit, delete) ever shows or changes the other user's projects.
- **SC-004**: All four project operations refuse 100% of calls without a valid login.
- **SC-005**: Signing in, signing out and signing in again can each be completed using only the keyboard.

## Assumptions

- **The login page belongs to Keycloak.** Its look, its wording and what it says about a wrong password are not part of this feature.
- **Session length follows Keycloak's standard settings.** This feature does not change them.
- **Signing out affects only the browser it happens in.** The user stays signed in on other devices. The API keeps accepting a token that was copied out of the browser until it expires, a few minutes later.
- **Signing in again loses unsaved text**, because it leaves the page. The text stays only until then, so the user can copy it first.
- **The API documentation stays readable without a login.** It contains no user data and is not reachable at the app's public address.
- **The API's agreement from feature 001 gains the 401 answer** on all four project operations. Nothing else in it changes.
- **The login server on the Kubernetes cluster is for learning, not for real users.** After it restarts, users may have to sign in again, but they keep their projects.
- **alice has the same permanent id in every setup**, because the older projects are tied to it. A setup without alice still works, but nobody can see those projects there.

### Out of Scope

- Creating an account, resetting a password and changing a profile.
- Roles, administrators and sharing projects with other users.
- An API operation that returns the current user (`/me`).
- A separate login for load tests, which belongs to feature 006.
- Login for Grafana, Prometheus and Argo CD, which keep their own.
