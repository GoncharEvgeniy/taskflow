# Data Model: Login

**Plan**: [plan.md](./plan.md) | **Migration**: `V3__add_user_subject.sql`

Only `app_user` changes. The table `project` stays as described in the [data model of feature 001](../001-projects/data-model.md).

## app_user

| Column | Type | Rules |
|--------|------|-------|
| `id` | `bigint` | Primary key, generated, as before |
| `subject` | `varchar(255)` | New. Required, unique (`app_user_subject_uq`). The user's permanent id on the login server, from the token's `sub` claim |

OpenID Connect limits `sub` to 255 characters.

Nothing else about a user is stored: no password, username or email address (FR-014).

## Migration of existing data

1. Add `subject` without the "required" rule.
2. Give user 1, the default user of feature 001, the fixed id that alice has in the realm file: `0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0a01`.
3. Make `subject` required and unique.

The projects are not touched. They still belong to user 1, who is now alice (FR-017, AC-004-28).

The id in the migration and the one in the realm file must stay the same. An applied migration cannot be edited, so alice's id in the realm file must never change.

In a new, empty database, alice's row exists before the first sign-in. This has no visible effect.

## Finding the current user

| Step | Behaviour |
|------|-----------|
| Look up | The row whose `subject` equals the token's `sub` |
| Not found | Add a row, then look it up again. If two first requests arrive together, both get the same row |

## Lifecycle

A row is added with a user's first API call and never changes. If an account is removed from the login server, its row and projects stay, and nobody can reach them.
