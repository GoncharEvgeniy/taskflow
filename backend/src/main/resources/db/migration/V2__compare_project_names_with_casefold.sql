-- lower() alone keeps the Greek final sigma apart from the normal one, so names that differ only in case could both be
-- used. casefold() alone does the same with the Turkish capital dotted I and the normal i.
drop index project_owner_name_uq;

-- pg_c_utf8 ignores case the same way whatever locale the server uses. Also serves lookups by owner.
create unique index project_owner_name_uq on project (owner_id, casefold(lower(name collate pg_c_utf8)));
