# Feature Specification: Projects

**Feature Branch**: `feat/001-projects`

**Created**: 2026-12-19

**Status**: Approved (2026-12-19)

**Input**: User description: "A user can create, list, rename and delete projects. A project has a name (1-100 chars, unique per user) and a description. Deleting a project deletes its tasks after confirmation. Empty state shows a "Create your first project" prompt. Login arrives in feature 004; until then the app has one default user who owns every project. Tasks arrive in feature 002; this feature only defines the delete rule. Number acceptance criteria AC-001-01, AC-001-02 and so on, written as Given/When/Then."

## Clarifications

### Session 2026-12-19

- Q: How many projects should one user be able to have, and should the list show them all at once? → A: No limit; show all projects at once, with the speed target guaranteed up to 100.
- Q: If a project is changed in one browser tab while an older version is still open for editing in another, what should happen when the older one is saved? → A: The last save wins, with no warning.
- Q: How should a long description, up to 1,000 characters and possibly several lines, appear in the project list? → A: Plain text, shortened to two lines with a "Show more" control that expands it in the list.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Create and see projects (Priority: P1)

A user opens TaskFlow and sees their projects. If they have none, the app invites them to create the first one. They enter a name and, if they want, a description, and the new project appears in the list.

**Why this priority**: Projects are the containers for all later work. Without creating and seeing them, nothing else in TaskFlow is usable.

**Independent Test**: Start with no projects, follow the prompt to create one, and confirm that it is listed and still there after reloading the app.

**Acceptance Scenarios**:

- **AC-001-01**: **Given** the user has no projects, **When** they open the project list, **Then** they see a "Create your first project" prompt that opens the create form.
- **AC-001-02**: **Given** the user has at least one project, **When** they open the project list, **Then** they see the name and description of every project they own, most recently created first, and the "Create your first project" prompt is not shown.
- **AC-001-03**: **Given** the create form is open, **When** the user submits a valid, unused name and a description, **Then** the project is saved and appears first in the list with that name and description.
- **AC-001-04**: **Given** the create form is open, **When** the user submits a valid, unused name and no description, **Then** the project is saved without a description.
- **AC-001-05**: **Given** the create form is open, **When** the user submits a name that is empty or only spaces or invisible characters, **Then** no project is created and the name field shows an error saying a name is required.
- **AC-001-06**: **Given** the create form is open, **When** the user submits a name of exactly 1 or exactly 100 characters, **Then** the project is created.
- **AC-001-07**: **Given** the create form is open, **When** the user submits a name of 101 characters, **Then** no project is created and the name field shows an error stating the 100-character limit.
- **AC-001-08**: **Given** the user owns a project named "Website", **When** they submit a new project named "Website", "website" or " Website ", **Then** no project is created and the name field shows an error saying the name is already in use.
- **AC-001-09**: **Given** the create form is open, **When** the user submits a description of 1,001 characters, **Then** no project is created and the description field shows an error stating the 1,000-character limit.
- **AC-001-10**: **Given** the user has created a project, **When** they reload the app, **Then** the project is still listed with the same name and description.
- **AC-001-29**: **Given** a project's description takes up more than two lines in the list, **When** the user opens the list, **Then** only the first two lines are shown, with a "Show more" control that expands the full description, including its line breaks, and a "Show less" control that shortens it again.
- **AC-001-30**: **Given** a project's description fits in two lines or is missing, **When** the user opens the list, **Then** no "Show more" control is shown for that project.
- **AC-001-31**: **Given** a project's description contains formatting code such as `<b>text</b>`, **When** the user views it in the list, **Then** it appears exactly as typed and is not applied as formatting.
- **AC-001-32**: **Given** the project list is still loading, **When** the user opens it, **Then** they see a loading message, not the "Create your first project" prompt.

---

### User Story 2 - Rename a project and edit its description (Priority: P2)

A user changes the name or description of an existing project because its purpose has changed or the text had a typo.

**Why this priority**: Names and descriptions go out of date, and without editing the only fix is to delete the project and lose its contents. The app is still useful without it.

**Independent Test**: With one existing project, change its name and confirm that the list shows the new name and the same description after a reload. Repeat, changing only the description.

**Acceptance Scenarios**:

- **AC-001-11**: **Given** the user owns a project, **When** they rename it to a valid, unused name, **Then** the list shows the new name, and the description and list position are unchanged.
- **AC-001-12**: **Given** the user is renaming a project, **When** they submit a name that is empty, only spaces or invisible characters, or longer than 100 characters, **Then** the project keeps its old name and the name field shows the matching error.
- **AC-001-13**: **Given** the user owns projects "Website" and "Mobile", **When** they rename "Mobile" to "website", **Then** "Mobile" keeps its name and the name field shows an error saying the name is already in use.
- **AC-001-14**: **Given** the user owns a project named "website", **When** they rename it to "Website", **Then** the rename succeeds, because a project does not conflict with itself.
- **AC-001-15**: **Given** the user is editing a project's name or description, **When** they cancel, **Then** the project keeps its old name and description.
- **AC-001-25**: **Given** the user owns a project, **When** they change only its description to a valid one, **Then** the list shows the new description, and the name and list position are unchanged.
- **AC-001-26**: **Given** the user owns a project with a description, **When** they clear the description and save, **Then** the project is saved without a description.
- **AC-001-27**: **Given** the user is editing a project, **When** they submit a description of 1,001 characters, **Then** the project keeps its old name and description and the description field shows an error stating the 1,000-character limit.

---

### User Story 3 - Delete a project (Priority: P3)

A user removes a project they no longer need. Because deletion is permanent and includes the project's tasks, the app asks them to confirm first.

**Why this priority**: Deleting keeps the list tidy, but users get value from creating and renaming projects without it.

**Independent Test**: With two existing projects, delete one, confirm, and check that only the other remains after a reload. Repeat, cancel, and check that nothing changed.

**Acceptance Scenarios**:

- **AC-001-16**: **Given** the user owns a project, **When** they choose to delete it, **Then** the app asks for confirmation, naming the project and stating that the project and all its tasks will be permanently deleted, and nothing is deleted yet.
- **AC-001-17**: **Given** the delete confirmation is shown, **When** the user confirms, **Then** the project is permanently deleted and disappears from the list, and all other projects are unchanged.
- **AC-001-18**: **Given** the delete confirmation is shown, **When** the user cancels, **Then** the project remains unchanged.
- **AC-001-19**: **Given** the user owns exactly one project, **When** they delete it and confirm, **Then** the "Create your first project" prompt is shown.
- **AC-001-20**: **Given** the user has deleted a project named "Website", **When** they create a new project named "Website", **Then** the project is created.

---

### Edge Cases

- **AC-001-21**: **Given** a project was already deleted, for example in another browser tab, **When** the user tries to edit or delete it, **Then** the app tells them the project no longer exists and removes it from the list.
- **AC-001-22**: **Given** two requests to create a project with the same name arrive at the same time, **When** both are processed, **Then** exactly one project is created and the other request gets the "already in use" error.
- **AC-001-23**: **Given** the project list cannot be loaded, **When** the user opens it, **Then** they see an error message with a way to retry, not the "Create your first project" prompt.
- **AC-001-24**: **Given** a create, edit or delete fails for an unexpected reason, **When** the failure is reported, **Then** the user sees an error message, any text they entered is kept, and the list does not show the change as done.
- **AC-001-28**: **Given** the same project is open for editing in two browser tabs, **When** the user saves valid changes in the first tab and then in the second, **Then** both saves succeed without a warning and the project has the name and description saved in the second tab.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Users MUST be able to create a project with a name and an optional description. (AC-001-03, AC-001-04, AC-001-10)
- **FR-002**: The system MUST remove leading and trailing whitespace (spaces of any kind, zero-width ones included, tabs and line breaks) from a project name before checking and saving it. A name of only invisible characters counts as empty. (AC-001-05, AC-001-08)
- **FR-003**: The system MUST reject a project name that is shorter than 1 or longer than 100 characters, on both create and rename. (AC-001-05, AC-001-06, AC-001-07, AC-001-12)
- **FR-004**: The system MUST reject a project name that another project of the same user already has, ignoring upper and lower case, on both create and rename. (AC-001-08, AC-001-13, AC-001-14, AC-001-20, AC-001-22)
- **FR-005**: The system MUST reject a description longer than 1,000 characters, on both create and edit. (AC-001-09, AC-001-27)
- **FR-006**: Users MUST be able to see all projects they own, with name and description, most recently created first, in a single list without paging. The system MUST NOT limit how many projects a user can have. (AC-001-02)
- **FR-013**: The system MUST treat descriptions as plain text and keep their line breaks. The list MUST shorten a description longer than two lines and let the user expand and shorten it in place. (AC-001-29, AC-001-30, AC-001-31)
- **FR-007**: The system MUST show a "Create your first project" prompt when, and only when, the list has loaded and the user has no projects. (AC-001-01, AC-001-02, AC-001-19, AC-001-23, AC-001-32)
- **FR-008**: Users MUST be able to change the name, the description or both of a project they own, including removing the description, without changing anything else about it. If the same project is edited more than once at the same time, the last save wins. (AC-001-11, AC-001-15, AC-001-25, AC-001-26, AC-001-28)
- **FR-009**: Users MUST be able to permanently delete a project they own, and the app MUST ask for confirmation first. (AC-001-16, AC-001-17, AC-001-18)
- **FR-010**: Every project MUST belong to exactly one user. Until feature 004 adds login, that user is a single default user who exists without any setup by the person using the app. (AC-001-02, AC-001-03)
- **FR-011**: The system MUST tell the user, in text, why an action was rejected or failed. Errors about a field MUST be shown with that field. (AC-001-05, AC-001-07, AC-001-08, AC-001-09, AC-001-12, AC-001-13, AC-001-21, AC-001-23, AC-001-24, AC-001-27)

### Delete Rule for Tasks (binding on feature 002)

- **FR-012**: Deleting a project MUST permanently delete all of its tasks together with it. Either the project and all its tasks are deleted, or nothing is.

Tasks do not exist yet, so this feature delivers only the confirmation wording (AC-001-16). Feature 002 MUST include acceptance criteria and tests that show FR-012 holds.

### Key Entities

- **Project**: A named container for work. It has a name (1-100 characters, unique among its owner's projects), an optional plain-text description (up to 1,000 characters, line breaks allowed), a creation time and one owner.
- **User**: The owner of projects. In this feature there is one default user, with no login or profile.
- **Task**: Introduced in feature 002. It belongs to one project and is deleted with it.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A first-time user can create their first project in under 30 seconds from opening the app, without instructions.
- **SC-002**: With up to 100 projects, the list is visible within 1 second of opening it, in at least 95% of attempts.
- **SC-003**: A created, edited or deleted project is shown correctly in the list within 1 second of submitting, in at least 95% of attempts.
- **SC-004**: No project is ever deleted without an explicit confirmation.
- **SC-005**: Every create, list, edit and delete flow can be completed using only the keyboard.

## Assumptions

- **The description can be edited after creation.** The original request listed only rename; the user added this on 2026-12-19.
- **Description is optional and limited to 1,000 characters.** The request gives no limit.
- **A character is one Unicode code point.** A simple emoji counts as one; combined emoji, such as flags, count as more.
- **Name uniqueness ignores case and surrounding spaces**, because names that differ only in those ways look like duplicates to a user.
- **The list is ordered most recently created first**, so a new project is immediately visible.
- **Deletion is permanent.** There is no undo, trash or archive.
- **The confirmation always mentions tasks**, even before feature 002, so its wording does not need to change later.

### Out of Scope

- Login, sign-up and more than one user (feature 004).
- Creating or showing tasks (feature 002).
- Searching, filtering, custom sorting or paging of projects.
- Sharing a project with other users.
- What happens to the default user's projects when login arrives; feature 004 decides this.
