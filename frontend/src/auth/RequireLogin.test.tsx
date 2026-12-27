import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { StrictMode } from 'react'
import { AuthProvider } from 'react-oidc-context'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setLogin } from '../api/http'
import App from '../App'
import { fakeServers, idToken, LOGIN_KEY, problem, storeLogin } from '../test/servers'
import { RequireLogin } from './RequireLogin'
import { createUserManager } from './userManager'

let servers: ReturnType<typeof fakeServers>

beforeEach(() => {
  servers = fakeServers()
  window.history.replaceState(null, '', '/')
})

afterEach(() => {
  vi.unstubAllGlobals()
  setLogin(undefined)
  localStorage.clear()
  sessionStorage.clear()
})

/** Opens the app. jsdom cannot leave the page, so going to the login server is only recorded. */
async function openApp() {
  const userManager = await createUserManager()
  const goToLogin = userManager.signinRedirect.bind(userManager)
  const signIn = vi
    .spyOn(userManager, 'signinRedirect')
    .mockImplementation(() => (servers.isLoginServerUp ? Promise.resolve() : goToLogin()))
  const signOut = vi.spyOn(userManager, 'signoutRedirect').mockResolvedValue(undefined)
  render(
    <StrictMode>
      <AuthProvider userManager={userManager}>
        <RequireLogin userManager={userManager}>
          <App />
        </RequireLogin>
      </AuthProvider>
    </StrictMode>,
  )
  return { signIn, signOut }
}

/** Gives the page time to do something that it should not do. */
const settle = () => act(() => new Promise((resolve) => setTimeout(resolve, 100)))

/** What the browser does when the Back button brings this page back as the user left it. */
function comeBack() {
  act(() => {
    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }))
  })
}

async function typeNewProject() {
  await userEvent.click(await screen.findByRole('button', { name: 'New project' }))
  await userEvent.type(screen.getByLabelText('Name'), 'Draft')
}

async function pressByKeyboard(name: string) {
  const button = await screen.findByRole('button', { name })
  act(() => (document.activeElement as HTMLElement | null)?.blur())
  for (let i = 0; i < 20 && document.activeElement !== button; i++) await userEvent.tab()
  expect(button).toHaveFocus()
  await userEvent.keyboard('{Enter}')
}

describe('signing in', () => {
  it('AC-004-01: a signed-out user is sent to the login page once and sees no projects', async () => {
    const { signIn } = await openApp()

    await waitFor(() => expect(signIn).toHaveBeenCalled())
    await settle()

    expect(signIn).toHaveBeenCalledOnce()
    expect(screen.queryByRole('heading', { name: 'Projects' })).toBeNull()
    expect(servers.authorizations).toEqual([])
  })

  it('AC-004-03, AC-004-05: a signed-in user sees projects and username without the login page', async () => {
    storeLogin('alice')

    const { signIn } = await openApp()

    expect(await screen.findByText('Secret plan')).toBeVisible()
    expect(screen.getByText('alice')).toBeVisible()
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeVisible()
    expect(new Set(servers.authorizations)).toEqual(new Set(['Bearer stored']))
    expect(signIn).not.toHaveBeenCalled()
  })

  it('AC-004-01: a user whose token expired while the app was closed is sent to the login page', async () => {
    storeLogin('alice', { seconds: -60 })

    const { signIn } = await openApp()

    await waitFor(() => expect(signIn).toHaveBeenCalledOnce())
    expect(screen.queryByRole('heading', { name: 'Projects' })).toBeNull()
  })

  it('AC-004-13, AC-004-27: "Sign out" goes to the sign-out of the login server, by keyboard too', async () => {
    storeLogin('alice')
    const { signIn, signOut } = await openApp()

    await pressByKeyboard('Sign out')

    await waitFor(() => expect(signOut).toHaveBeenCalledOnce())
    await settle()
    expect(signIn).not.toHaveBeenCalled()
  })

  it('AC-004-06: a token is renewed before it expires, and the page is not interrupted', async () => {
    storeLogin('alice', { seconds: 30 })
    const { signIn } = await openApp()
    await typeNewProject()

    await waitFor(() => expect(localStorage.getItem(LOGIN_KEY)).toContain('renewed'), { timeout: 4000 })
    await settle()

    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
    expect(screen.queryByRole('alert')).toBeNull()
    expect(signIn).not.toHaveBeenCalled()
  })

  it('AC-004-06: a request made after the token has expired renews it first', async () => {
    storeLogin('alice')
    await openApp()
    await typeNewProject()
    // As after the computer was asleep: the time to renew the token in the background has passed.
    storeLogin('alice', { seconds: -60, token: 'expired' })
    servers.authorizations = []

    await userEvent.click(screen.getByRole('button', { name: 'Create' }))

    await waitFor(() => expect(servers.authorizations[0]).toBe('Bearer renewed'))
    expect(servers.authorizations).not.toContain('Bearer expired')
  })

  it('AC-004-19, AC-004-27: an unreachable login server is reported, and "Try again" works by keyboard', async () => {
    servers.isLoginServerUp = false
    const { signIn } = await openApp()

    expect(await screen.findByRole('alert')).toHaveTextContent('You could not be signed in.')
    await settle()
    expect(signIn).toHaveBeenCalledOnce()

    servers.isLoginServerUp = true
    await pressByKeyboard('Try again')
    await waitFor(() => expect(signIn).toHaveBeenCalledTimes(2))
  })

  it('AC-004-20: a sign-in that did not succeed is reported, and "Try again" goes to the login page', async () => {
    window.history.replaceState(null, '', '/?error=access_denied&state=unknown')
    const { signIn } = await openApp()

    expect(await screen.findByRole('alert')).toHaveTextContent('You could not be signed in.')
    await settle()
    expect(signIn).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(signIn).toHaveBeenCalledOnce())
  })

  it('AC-004-20: a user who comes back from the login page with the Back button can try again', async () => {
    const { signIn } = await openApp()
    await waitFor(() => expect(signIn).toHaveBeenCalledOnce())

    comeBack()

    expect(await screen.findByRole('alert')).toHaveTextContent('You could not be signed in.')
    await settle()
    expect(signIn).toHaveBeenCalledOnce()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(signIn).toHaveBeenCalledTimes(2))
  })

  it('AC-004-05: a page from before the sign-in shows the projects if the user comes back to it', async () => {
    const { signIn } = await openApp()
    await waitFor(() => expect(signIn).toHaveBeenCalledOnce())
    storeLogin('alice')

    comeBack()

    expect(await screen.findByText('Secret plan')).toBeVisible()
    expect(screen.getByText('alice')).toBeVisible()
    expect(screen.queryByRole('alert')).toBeNull()
  })
})

const ENDED = 'Your session has ended.'
const refuse = () => problem(401, 'Unauthorized', 'Please sign in again.')
const refuseRenewal = () => Response.json({ error: 'invalid_grant' }, { status: 400 })

/** What the browser does in this tab when another tab changes the stored login. */
function inAnotherTab(change: () => void) {
  act(() => {
    change()
    window.dispatchEvent(new StorageEvent('storage', { key: LOGIN_KEY, storageArea: localStorage }))
  })
}

function expectNothingOfTheUser() {
  expect(screen.queryByText('Secret plan')).toBeNull()
  expect(screen.queryByLabelText('Name')).toBeNull()
  expect(screen.queryByText('alice')).toBeNull()
}

describe('when the session ends', () => {
  it('AC-004-16, AC-004-18: a refused renewal is reported, and the page stays until the user signs in again', async () => {
    servers.token = refuseRenewal
    storeLogin('alice', { seconds: 30 })
    const { signIn } = await openApp()

    expect(await screen.findByText(ENDED, undefined, { timeout: 4000 })).toHaveRole('alert')
    await settle()
    expect(screen.getByText('Secret plan')).toBeVisible()
    expect(signIn).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(signIn).toHaveBeenCalledOnce()
  })

  it('AC-004-16, AC-004-21, AC-004-27: a 401 is reported without a redirect, even for a new login', async () => {
    servers.api = refuse
    storeLogin('alice')
    const { signIn } = await openApp()

    expect(await screen.findByText(ENDED)).toHaveRole('alert')
    await settle()
    expect(signIn).not.toHaveBeenCalled()

    await pressByKeyboard('Sign in again')
    expect(signIn).toHaveBeenCalledOnce()
  })

  it.each([
    ['the API refuses the token', { seconds: 300 }],
    ['the token has expired and cannot be renewed', { seconds: -60 }],
  ])('AC-004-17: a form keeps its text and asks to sign in again if %s', async (_case, login) => {
    storeLogin('alice')
    const { signIn } = await openApp()
    await typeNewProject()
    servers.api = refuse
    servers.token = refuseRenewal
    storeLogin('alice', login)

    await userEvent.click(screen.getByRole('button', { name: 'Create' }))

    expect(await screen.findByText('Please sign in again.')).toBeVisible()
    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
    expect(screen.getByText(ENDED)).toBeInTheDocument()
    await settle()
    expect(signIn).not.toHaveBeenCalled()
  })

  it('AC-004-22: an unreachable login server during a renewal does not mean that the session has ended', async () => {
    storeLogin('alice')
    await openApp()
    await typeNewProject()
    servers.isLoginServerUp = false
    storeLogin('alice', { seconds: -60 })

    await userEvent.click(screen.getByRole('button', { name: 'Create' }))

    expect(await screen.findByText('Something went wrong. Please try again.')).toBeVisible()
    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
    expect(screen.queryByText(ENDED)).toBeNull()
  })

  it('AC-004-22: a failed renewal in the background does not mean that the session has ended', async () => {
    servers.isLoginServerUp = false
    storeLogin('alice', { seconds: 30 })
    await openApp()
    await screen.findByText('Secret plan')

    await act(() => new Promise((resolve) => setTimeout(resolve, 1500)))

    expect(screen.queryByText(ENDED)).toBeNull()
    expect(screen.getByText('Secret plan')).toBeVisible()
  })

  it('AC-004-22: an error inside the login server does not mean that the session has ended', async () => {
    servers.token = () => Response.json({ error: 'unknown_error' }, { status: 500 })
    storeLogin('alice', { seconds: 30 })
    await openApp()
    await screen.findByText('Secret plan')

    await act(() => new Promise((resolve) => setTimeout(resolve, 1500)))

    expect(screen.queryByText(ENDED)).toBeNull()
    expect(screen.getByText('Secret plan')).toBeVisible()
  })

  it('AC-004-16, AC-004-19: the message stays if the login server cannot be reached for signing in again', async () => {
    servers.token = refuseRenewal
    storeLogin('alice', { seconds: 30 })
    const { signIn } = await openApp()
    await screen.findByText(ENDED, undefined, { timeout: 4000 })
    servers.isLoginServerUp = false

    await userEvent.click(screen.getByRole('button', { name: 'Sign in again' }))

    expect(await screen.findByText('You could not be signed in.')).toHaveRole('alert')
    expect(screen.getByText(ENDED)).toBeVisible()
    servers.isLoginServerUp = true
    await userEvent.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(signIn).toHaveBeenCalledTimes(2)
  })

  it('AC-004-22: a 500 from the API does not mean that the session has ended', async () => {
    servers.api = () => problem(500, 'Internal Server Error', 'Something went wrong. Please try again.')
    storeLogin('alice')
    await openApp()

    expect(await screen.findByText(/Projects could not be loaded/)).toBeVisible()
    expect(screen.queryByText(ENDED)).toBeNull()
  })

  it('AC-004-06: the message disappears when a renewal succeeds after all', async () => {
    servers.api = (_method, authorization) =>
      authorization === 'Bearer renewed' ? Response.json([]) : refuse()
    storeLogin('alice', { seconds: 62 })
    await openApp()
    await screen.findByText(ENDED)

    await waitFor(() => expect(screen.queryByText(ENDED)).toBeNull(), { timeout: 6000 })
  }, 10_000)

  it('AC-004-17: a form stays open if another tab starts to sign in after the token has expired', async () => {
    storeLogin('alice')
    const { signIn } = await openApp()
    await typeNewProject()

    inAnotherTab(() => {
      storeLogin('alice', { seconds: -60 })
      localStorage.setItem('oidc.some-state', '{}')
    })
    await settle()

    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
    expect(signIn).not.toHaveBeenCalled()
  })

  it('AC-004-18: the message disappears when the same user signs in again in another tab', async () => {
    storeLogin('alice')
    await openApp()
    await typeNewProject()
    servers.api = refuse
    await userEvent.click(screen.getByRole('button', { name: 'Create' }))
    await screen.findByText(ENDED)

    inAnotherTab(() => storeLogin('alice', { token: 'newer' }))

    await waitFor(() => expect(screen.queryByText(ENDED)).toBeNull())
    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
  })
})

describe('signing out', () => {
  it.each([
    ['AC-004-29: after signing out', () => localStorage.removeItem(LOGIN_KEY)],
    ['AC-004-15: after another user has signed in', () => storeLogin('bob')],
  ])('%s in another tab, this one hides everything within 1 second', async (_case, change) => {
    storeLogin('alice')
    const { signIn } = await openApp()
    await typeNewProject()

    inAnotherTab(change)

    expect(await screen.findByText(ENDED, undefined, { timeout: 1000 })).toHaveRole('alert')
    expectNothingOfTheUser()
    expect(screen.queryByText('bob')).toBeNull()
    await settle()
    expect(signIn).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(signIn).toHaveBeenCalledOnce()
  })

  it.each([
    ['AC-004-29: after signing out', () => localStorage.removeItem(LOGIN_KEY)],
    ['AC-004-15: after another user has signed in', () => storeLogin('bob')],
  ])('%s elsewhere, a page that comes back with the Back button hides everything', async (_case, change) => {
    storeLogin('alice')
    await openApp()
    await typeNewProject()
    // A page that the user has left gets no event for this.
    change()

    comeBack()

    expect(await screen.findByText(ENDED)).toHaveRole('alert')
    expectNothingOfTheUser()
    expect(screen.queryByText('bob')).toBeNull()
  })

  it('AC-004-17: a page that comes back while the user is still signed in keeps the entered text', async () => {
    storeLogin('alice')
    await openApp()
    await typeNewProject()

    comeBack()
    await settle()

    expect(screen.getByLabelText('Name')).toHaveValue('Draft')
    expect(screen.queryByText(ENDED)).toBeNull()
  })

  it('AC-004-13: a page that comes back after signing out offers to sign in again', async () => {
    storeLogin('alice')
    const { signIn, signOut } = await openApp()
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))
    await waitFor(() => expect(signOut).toHaveBeenCalledOnce())

    comeBack()

    expect(await screen.findByText(ENDED)).toHaveRole('alert')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(signIn).toHaveBeenCalledOnce()
  })

  it('AC-004-13, AC-004-24: signs out without the ID token if the login server was set up again', async () => {
    // It would answer with an error page, because the token was signed with a key that it no longer has.
    servers.keys = () => Response.json({ keys: [{ kid: 'new-key' }] })
    storeLogin('alice')
    const { signOut } = await openApp()

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))

    await waitFor(() =>
      expect(signOut).toHaveBeenCalledExactlyOnceWith({
        extraQueryParams: { client_id: 'taskflow-frontend' },
      }),
    )
  })

  it('AC-004-13: hides everything and tells the login server whose session to end', async () => {
    storeLogin('alice')
    const { signOut } = await openApp()
    await screen.findByText('Secret plan')

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }))

    // Without the ID token, the login server would ask for a confirmation.
    await waitFor(() =>
      expect(signOut).toHaveBeenCalledExactlyOnceWith({ id_token_hint: idToken({ sub: 'id-of-alice' }) }),
    )
    expectNothingOfTheUser()
    expect(localStorage.getItem(LOGIN_KEY)).toBeNull()
  })

  it.each([
    ['does not answer', () => (servers.isLoginServerUp = false)],
    ['answers with an error', () => (servers.metadata = () => new Response(null, { status: 503 }))],
  ])('AC-004-27, AC-004-30: if the login server %s, it hides everything, says so and can be repeated', async (_case, breakLoginServer) => {
    storeLogin('alice')
    const { signIn, signOut } = await openApp()
    await screen.findByText('Secret plan')
    const { metadata } = servers
    breakLoginServer()

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('You may still be signed in on the login server')
    expectNothingOfTheUser()
    // This is what the other tabs react to.
    expect(localStorage.getItem(LOGIN_KEY)).toBeNull()
    await settle()
    expect(signIn).not.toHaveBeenCalled()
    expect(signOut).not.toHaveBeenCalled()

    servers.isLoginServerUp = true
    servers.metadata = metadata
    await pressByKeyboard('Try signing out again')
    await waitFor(() =>
      expect(signOut).toHaveBeenCalledExactlyOnceWith({ id_token_hint: idToken({ sub: 'id-of-alice' }) }),
    )
    expect(signIn).not.toHaveBeenCalled()
  })
})
