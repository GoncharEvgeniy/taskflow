import { act, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { OidcClient } from 'oidc-client-ts'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { AUTHORITY, fakeServers, LOGIN_KEY } from './test/servers'

let servers: ReturnType<typeof fakeServers>

beforeEach(() => {
  servers = fakeServers()
  vi.resetModules()
  document.body.innerHTML = '<div id="root"></div>'
})

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
  window.history.replaceState(null, '', '/')
})

function openApp() {
  return act(() => import('./main'))
}

/** What the library leaves in the browser before it goes to the login page. */
async function startSignIn() {
  const client = new OidcClient({
    authority: AUTHORITY,
    client_id: 'taskflow-frontend',
    redirect_uri: `${window.location.origin}/`,
  })
  const { url } = await client.createSigninRequest({ request_type: 'si:r' })
  return new URL(url).searchParams.get('state')!
}

function idToken(claims: object) {
  const encode = (part: object) => btoa(JSON.stringify(part)).replace(/=+$/, '')
  return `${encode({ alg: 'RS256' })}.${encode(claims)}.signature`
}

it('AC-004-02: a return from the login page completes the sign-in and shows the project list', async () => {
  const state = await startSignIn()
  window.history.replaceState(null, '', `/?code=login-code&state=${state}`)
  servers.token = () =>
    Response.json({
      access_token: 'new',
      refresh_token: 'refresh',
      id_token: idToken({ sub: 'id-of-alice', preferred_username: 'alice', iss: AUTHORITY }),
      expires_in: 300,
      token_type: 'Bearer',
    })

  await openApp()

  expect(await screen.findByText('Secret plan')).toBeVisible()
  expect(screen.getByText('alice')).toBeVisible()
  expect(new Set(servers.authorizations)).toEqual(new Set(['Bearer new']))
  expect(localStorage.getItem(LOGIN_KEY)).toContain('id-of-alice')
  // A reload must not send the used code again.
  expect(window.location.href).toBe(`${window.location.origin}/projects`)
})

it('AC-004-19: an app that cannot find its login server says so, and "Try again" starts it again', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {})
  servers.config = () => new Response('Bad Gateway', { status: 502 })
  await openApp()

  expect(await screen.findByRole('alert')).toHaveTextContent('You could not be signed in.')

  const config = vi.fn(() => Response.json({}))
  servers.config = config
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

  await waitFor(() => expect(config).toHaveBeenCalledOnce())
  expect(await screen.findByRole('alert')).toHaveTextContent('You could not be signed in.')
})
