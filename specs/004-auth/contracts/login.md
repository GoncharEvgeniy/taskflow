# Contract: Login

**Plan**: [../plan.md](../plan.md)

What the login server, the frontend, the backend and the person who sets them up rely on. The project operations stay in [projects-api.yaml](../../001-projects/contracts/projects-api.yaml), which gains the 401 answer.

## Settings

| Setting | Used by | Local stack | Kubernetes, local overlay | Kubernetes, prod overlay |
|---------|---------|-------------|---------------------------|--------------------------|
| `OIDC_ISSUER` | Backend | `http://localhost:8180/realms/taskflow` | `http://keycloak.localhost/realms/taskflow` | `https://keycloak.example.com/realms/taskflow` |
| `OIDC_JWKS` | Backend | `http://keycloak:8180/realms/taskflow/protocol/openid-connect/certs` | `http://keycloak:8080/realms/taskflow/protocol/openid-connect/certs` | Same as the local overlay |
| `OIDC_AUTHORITY` | Frontend container | Same as `OIDC_ISSUER` | Same as `OIDC_ISSUER` | Same as `OIDC_ISSUER` |

All three are required. An app stops at startup with a message that names a missing one.

In both overlays, Keycloak's own public address and its Ingress use the host in `OIDC_ISSUER`. `keycloak.example.com` is a placeholder, like `taskflow.example.com`, and its certificate comes from the Secret `keycloak-tls`.

A backend started outside Docker uses `localhost:8180` in both of its settings.

## Secrets

| Value | Local stack, in `deploy/docker/.env` | Kubernetes, in the Secret `keycloak-secrets` |
|-------|--------------------------------------|----------------------------------------------|
| Password of the Keycloak user `admin` | `KEYCLOAK_ADMIN_PASSWORD` | `KC_BOOTSTRAP_ADMIN_PASSWORD` |
| Password of alice and bob | `TEST_USER_PASSWORD` | `TEST_USER_PASSWORD` |

Neither is in the repository. Keycloak does not start without both. `TEST_USER_PASSWORD` must not contain `"` or `\`, because Keycloak copies it into the realm file as it is.

## Client on the login server

| | |
|---|---|
| Realm | `taskflow` |
| Client | `taskflow-frontend`, public, authorization code flow with PKCE (S256) |
| Addresses to return to, after signing in and out | `http://localhost:5173/`, `http://localhost:3000/`, `http://taskflow.localhost/` |
| Web origins, from which a page may ask for tokens | The same three, without the final `/` |
| Audience of its access tokens | `taskflow-api` |

The ID token carries the username in `preferred_username`. The page shows it.

## Test users

| Username | Permanent id |
|----------|--------------|
| `alice` | `0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0a01` |
| `bob` | `0b6f3c1e-5d0a-4a57-9d1c-6a1f3f0c0b02` |

alice's id must never change, because a migration refers to it.

## Frontend configuration

`GET /config.json` at the app's address, without a login:

```json
{ "authority": "http://localhost:8180/realms/taskflow" }
```

It must not be cached without checking for a newer version.

## Calling the API

Every request to `/api/v1` carries `Authorization: Bearer <access token>`.

| Token | Answer |
|-------|--------|
| Valid | As described in the API contract |
| Missing, expired, altered, or from another login server | 401 |
| For another app, or without a user | 401 |
| Cannot be checked, because the keys cannot be fetched | 500 |

Both errors use `application/problem+json`:

```json
{ "title": "Unauthorized", "status": 401, "detail": "Please sign in again." }
```

A 401 also has the header `WWW-Authenticate: Bearer`, with `error="invalid_token"` if there was a token.

The backend uses four claims: `iss` must equal `OIDC_ISSUER`, `aud` must contain `taskflow-api`, `exp` must be in the future, and `sub` identifies the user and must not be empty.

## Open without a token

These are on the backend's own port only, not at the app's public address: `/actuator/health`, its liveness and readiness checks, `/actuator/prometheus`, the API documentation (`/v3/api-docs`, `/swagger-ui.html`), and `/.well-known/oauth-protected-resource`, which Spring Security adds.
