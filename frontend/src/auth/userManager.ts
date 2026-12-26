import { UserManager, WebStorageStateStore } from 'oidc-client-ts'

/** Asks for the address of the login server at runtime, so that one image works in every environment. */
export async function createUserManager() {
  const response = await fetch('/config.json')
  if (!response.ok) throw new Error(`Unexpected ${response.status} response for /config.json`)
  const { authority } = (await response.json()) as { authority?: string }
  if (!authority) throw new Error('/config.json does not contain the address of the login server')

  const appUrl = `${window.location.origin}/`
  return new UserManager({
    authority,
    client_id: 'taskflow-frontend',
    redirect_uri: appUrl,
    post_logout_redirect_uri: appUrl,
    // Shared by all tabs, so that signing out reaches every one of them.
    userStore: new WebStorageStateStore({ store: window.localStorage }),
  })
}
