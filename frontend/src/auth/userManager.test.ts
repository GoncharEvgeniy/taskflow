import { User } from 'oidc-client-ts'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AUTHORITY, fakeServers, LOGIN_KEY, storeLogin } from '../test/servers'
import { createUserManager } from './userManager'

let servers: ReturnType<typeof fakeServers>

beforeEach(() => {
  servers = fakeServers()
})

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

describe('createUserManager', () => {
  it('AC-004-01: takes the address of the login server from /config.json', async () => {
    servers.config = () => Response.json({ authority: 'http://login.test/realms/taskflow' })

    const { settings } = await createUserManager()

    expect(settings.authority).toBe('http://login.test/realms/taskflow')
    expect(settings.client_id).toBe('taskflow-frontend')
    expect(settings.redirect_uri).toBe(`${window.location.origin}/`)
    expect(settings.post_logout_redirect_uri).toBe(`${window.location.origin}/`)
  })

  it.each([
    ['is missing', () => new Response('Not Found', { status: 404 })],
    ['is a page of the app instead', () => new Response('<!doctype html>', { status: 200 })],
    ['has no address', () => Response.json({})],
    ['has an empty address', () => Response.json({ authority: '' })],
  ])('AC-004-19: fails if /config.json %s', async (_case, config) => {
    servers.config = config

    await expect(createUserManager()).rejects.toThrow()
  })

  it('AC-004-05: keeps the login in localStorage, where every tab finds it', async () => {
    const userManager = await createUserManager()

    await userManager.storeUser(
      new User({
        access_token: 'token',
        token_type: 'Bearer',
        profile: { sub: 'alice', iss: '', aud: '', exp: 0, iat: 0 },
      }),
    )

    expect(localStorage.getItem(LOGIN_KEY)).toContain('"access_token":"token"')
  })

  it.each([
    ['AC-004-14: a renewal does not undo a sign-out', () => localStorage.removeItem(LOGIN_KEY)],
    ['AC-004-15: a renewal does not replace the login of the next user', () => storeLogin('bob')],
    ['AC-004-18: a renewal does not replace a newer login of the same user', () => storeLogin('alice', { session: 'second' })],
  ])('%s that happened while it was on its way', async (_case, change) => {
    storeLogin('alice')
    const userManager = await createUserManager()
    const answer = servers.token
    let sendAnswer = () => {}
    servers.token = () =>
      new Promise((resolve) => {
        sendAnswer = () => resolve(answer())
      })
    const onUserLoaded = vi.fn()
    userManager.events.addUserLoaded(onUserLoaded)

    const renewal = userManager.signinSilent()
    renewal.catch(() => {})
    await vi.waitFor(() => expect(fetch).toHaveBeenCalledWith(`${AUTHORITY}/token`, expect.anything()))
    change()
    const after = localStorage.getItem(LOGIN_KEY)
    sendAnswer()

    await expect(renewal).rejects.toThrow('no longer signed in')
    expect(localStorage.getItem(LOGIN_KEY)).toBe(after)
    expect(onUserLoaded).not.toHaveBeenCalled()
  })

  it('AC-004-19: waits at most 10 seconds for every answer that it needs', async () => {
    storeLogin('alice')
    const userManager = await createUserManager()
    await userManager.signinSilent()

    const requests = vi.mocked(fetch).mock.calls
    expect(requests.map(([url]) => url)).toEqual([
      '/config.json',
      `${AUTHORITY}/.well-known/openid-configuration`,
      `${AUTHORITY}/token`,
    ])
    for (const [url, init] of requests) expect(init?.signal, url as string).toBeInstanceOf(AbortSignal)
    expect(userManager.settings.requestTimeoutInSeconds).toBe(10)
    expect(userManager.settings.silentRequestTimeoutInSeconds).toBe(10)
  })
})
