import { User } from 'oidc-client-ts'
import { vi } from 'vitest'

export const AUTHORITY = 'http://localhost:8180/realms/taskflow'
export const LOGIN_KEY = `oidc.user:${AUTHORITY}:taskflow-frontend`

const KEY_ID = 'key-of-the-login-server'
const PROJECT = { id: 1, name: 'Secret plan', description: null, createdAt: '2026-12-19T10:00:00Z' }

export function problem(status: number, title: string, detail: string) {
  return Response.json(
    { title, status, detail },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** Answers every request of the page. A test can change a part to see how the page reacts. */
export function fakeServers() {
  const servers = {
    isLoginServerUp: true,
    config: () => Response.json({ authority: AUTHORITY }),
    token: (): Response | Promise<Response> =>
      Response.json({
        access_token: 'renewed',
        refresh_token: 'next',
        expires_in: 300,
        token_type: 'Bearer',
      }),
    metadata: () =>
      Response.json({
        issuer: AUTHORITY,
        authorization_endpoint: `${AUTHORITY}/auth`,
        token_endpoint: `${AUTHORITY}/token`,
        end_session_endpoint: `${AUTHORITY}/logout`,
        jwks_uri: `${AUTHORITY}/certs`,
      }),
    keys: () => Response.json({ keys: [{ kid: KEY_ID }] }),
    /** Gets the method and the Authorization header. */
    api: (method: string, authorization: string | null): Response => {
      void authorization
      return method === 'GET' ? Response.json([PROJECT]) : Response.json(PROJECT, { status: 201 })
    },
    /** The Authorization header of every API request so far. */
    authorizations: [] as (string | null)[],
  }

  function answer(url: string, init?: RequestInit) {
    if (url === '/config.json') return servers.config()
    if (url.startsWith('/api/')) {
      const authorization = new Headers(init?.headers).get('Authorization')
      servers.authorizations.push(authorization)
      return servers.api(init?.method ?? 'GET', authorization)
    }
    if (!servers.isLoginServerUp) throw new TypeError('Failed to fetch')
    if (url === `${AUTHORITY}/.well-known/openid-configuration`) return servers.metadata()
    if (url === `${AUTHORITY}/token`) return servers.token()
    if (url === `${AUTHORITY}/certs`) return servers.keys()
    throw new Error(`Unexpected request to ${url}`)
  }

  vi.stubGlobal(
    'fetch',
    vi.fn((url: string, init?: RequestInit) => new Promise((resolve) => resolve(answer(url, init)))),
  )
  return servers
}

export function idToken(claims: object) {
  const encode = (part: object) => btoa(JSON.stringify(part)).replace(/=+$/, '')
  return `${encode({ alg: 'RS256', kid: KEY_ID })}.${encode(claims)}.signature`
}

/** Leaves the browser as if this user had signed in earlier. The token expires after the given seconds. */
export function storeLogin(username: string, { seconds = 300, token = 'stored', session = 'first' } = {}) {
  const now = Math.floor(Date.now() / 1000)
  const user = new User({
    access_token: token,
    refresh_token: 'refresh',
    id_token: idToken({ sub: `id-of-${username}` }),
    token_type: 'Bearer',
    expires_at: now + seconds,
    profile: {
      sub: `id-of-${username}`,
      sid: session,
      preferred_username: username,
      iss: AUTHORITY,
      aud: 'taskflow-frontend',
      exp: now + seconds,
      iat: now,
    },
  })
  localStorage.setItem(LOGIN_KEY, user.toStorageString())
}
