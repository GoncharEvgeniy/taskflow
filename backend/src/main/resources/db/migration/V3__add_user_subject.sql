-- The user's permanent id on the login server, from the token's "sub" claim. Nothing else about a user is stored.
alter table app_user add column subject varchar(255);

-- alice takes over the default user and so every project from before the login. This is alice's fixed id in
-- deploy/k8s/base/keycloak/taskflow-realm.json, which must therefore never change.
update app_user set subject = '0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0a01' where id = 1;

alter table app_user
    alter column subject set not null,
    add constraint app_user_subject_uq unique (subject);
