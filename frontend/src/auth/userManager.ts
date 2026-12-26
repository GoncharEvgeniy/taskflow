import {
  User,
  UserManager,
  WebStorageStateStore,
  type SigninRedirectArgs,
  type UseRefreshTokenArgs,
} from 'oidc-client-ts'

const TIMEOUT_SECONDS = 10

class LoginManager extends UserManager {
  /**
   * Asks the login server first. The library remembers its addresses, so the browser could leave the app for one that
   * no longer answers.
   */
  override async signinRedirect(args?: SigninRedirectArgs) {
    const response = await fetch(this.settings.metadataUrl, {
      cache: 'no-store',
      signal: AbortSignal.timeout(TIMEOUT_SECONDS * 1000),
    })
    if (!response.ok) throw new Error(`Unexpected ${response.status} response from the login server`)
    await super.signinRedirect(args)
  }

  /**
   * The same as in the library, with two additions: a time limit, and a check that the login is still there. Without
   * the check, an answer that arrives after signing out in any tab would sign the user in again.
   */
  protected override async _useRefreshToken(args: UseRefreshTokenArgs) {
    const response = await this._client.useRefreshToken({
      ...args,
      timeoutInSeconds: this.settings.silentRequestTimeoutInSeconds,
    })
    const user = new User({ ...args.state, ...response })
    const stored = await this._loadUser()
    if (stored?.profile.sub !== user.profile.sub || stored.profile.sid !== user.profile.sid) {
      throw new Error('The login was not renewed, because its user is no longer signed in')
    }
    await this.storeUser(user)
    await this._events.load(user)
    return user
  }
}

/** Asks for the address of the login server at runtime, so that one image works in every environment. */
export async function createUserManager() {
  const response = await fetch('/config.json', { signal: AbortSignal.timeout(TIMEOUT_SECONDS * 1000) })
  if (!response.ok) throw new Error(`Unexpected ${response.status} response for /config.json`)
  const { authority } = (await response.json()) as { authority?: string }
  if (!authority) throw new Error('/config.json does not contain the address of the login server')

  const appUrl = `${window.location.origin}/`
  return new LoginManager({
    authority,
    client_id: 'taskflow-frontend',
    redirect_uri: appUrl,
    post_logout_redirect_uri: appUrl,
    // For every request to the login server except a renewal. The library has no limit of its own.
    requestTimeoutInSeconds: TIMEOUT_SECONDS,
    silentRequestTimeoutInSeconds: TIMEOUT_SECONDS,
    // Shared by all tabs, so that signing out reaches every one of them.
    userStore: new WebStorageStateStore({ store: window.localStorage }),
  })
}
