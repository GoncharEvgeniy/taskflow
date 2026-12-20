# Data Model: Projects

**Plan**: [plan.md](./plan.md) | **Migrations**: `V1__create_app_user_and_project.sql`, `V2__compare_project_names_with_casefold.sql`

## app_user

| Column | Type | Rules |
|--------|------|-------|
| `id` | `bigint` | Primary key, generated, starting at 2 |

The migration inserts one row with `id` 1, the default user. Generated ids start at 2 so that they never clash with it. Feature 004 adds login columns in its own migration.

The backend has no entity for this table yet, because nothing reads it. `CurrentUser` returns the id 1.

## project

| Column | Type | Rules |
|--------|------|-------|
| `id` | `bigint` | Primary key, generated |
| `owner_id` | `bigint` | Required, references `app_user(id)` |
| `name` | `varchar(100)` | Required, not empty |
| `description` | `varchar(1000)` | Optional; null means no description |
| `created_at` | `timestamptz` | Required, set once by the backend on creation |

**Unique index** `project_owner_name_uq` on `(owner_id, casefold(lower(name COLLATE pg_c_utf8)))`. It also serves lookups by owner, so no other index is needed.

The database check that `name` is not empty is a safety net. Users see errors from the request validation below.

## Relationships

- One user owns many projects; each project has exactly one owner, which never changes.
- Feature 002 adds tasks, each belonging to one project and deleted with it (FR-012).

## Validation

Applied to both create and update, after cleaning the input.

| Field | Cleaning | Rule | Message | Requirement |
|-------|----------|------|---------|-------------|
| `name` | Remove leading and trailing whitespace; a name of only invisible characters becomes empty (research.md, section 4) | Not empty | Name is required | FR-002, FR-003 |
| `name` | Same | At most 100 characters | Name must be at most 100 characters | FR-003 |
| `name` | Same | Not used by another project of the same owner, ignoring case | Name is already in use | FR-004 |
| `description` | Blank becomes null; otherwise kept as typed | At most 1,000 characters | Description must be at most 1,000 characters | FR-005, FR-013 |
| Both | None | No NUL character or unpaired surrogate | Contains an unsupported character | Research, section 4 |

## Queries

Every query includes the owner, so another user's project is treated as missing.

| Operation | Behaviour |
|-----------|-----------|
| List | By owner, ordered by `created_at` then `id`, both descending |
| Find for update or delete | By `id` and owner; missing gives "not found" |
| Lock before an update | The owner's `app_user` row, until the transaction ends (research.md, section 3) |

## Lifecycle

A project is created, edited any number of times, then permanently deleted. There are no other states. Editing changes only `name` and `description`, so the list position stays the same. There is no version column, because the last save wins.
