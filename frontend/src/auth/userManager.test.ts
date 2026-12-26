import { User } from 'oidc-client-ts'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fakeServers, LOGIN_KEY } from '../test/servers'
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
})
