import { ErrorResponse, type UserManager } from 'oidc-client-ts'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useAuth, useAutoSignin } from 'react-oidc-context'
import { setLogin } from '../api/http'

const LOGIN_SERVER_TIMEOUT_MS = 5_000

/** Only an answer from the login server ends a session. A failed connection says nothing about it. */
function isRefusal(error: unknown): boolean {
  if (error instanceof ErrorResponse) return true
  // The React package wraps the errors of a renewal in the background.
  return error instanceof Object && 'innerError' in error && isRefusal(error.innerError)
}

async function accessToken(userManager: UserManager) {
  let user = await userManager.getUser()
  // The library renews a token in time, but not while the computer is asleep.
  if (user?.expired) {
    try {
      user = await userManager.signinSilent()
    } catch (error) {
      // After a refusal the old token is sent, so that the API's 401 tells the user to sign in again.
      if (!isRefusal(error)) throw error
    }
  }
  return user?.access_token
}

export function SignInFailed({ onRetry }: { onRetry: () => void }) {
  return (
    <main>
      <p role="alert">You could not be signed in.</p>
      <button type="button" onClick={onRetry}>
        Try again
      </button>
    </main>
  )
}

/** Goes to the login page, once. */
function SignIn() {
  const auth = useAuth()
  const { error } = useAutoSignin()

  if (error) return <SignInFailed onRetry={() => void auth.signinRedirect()} />
  return <p role="status">Signing you in…</p>
}

/** Does not go to the login page by itself: a wrong setting would then send the browser round in circles. */
function SessionEnded() {
  const auth = useAuth()

  return (
    <section className="session-ended">
      <p role="alert">Your session has ended.</p>
      <button type="button" onClick={() => void auth.signinRedirect()}>
        Sign in again
      </button>
    </section>
  )
}

interface RequireLoginProps {
  userManager: UserManager
  children: ReactNode
}

/** Shows the app to signed-in users only. Everyone else goes to the login page. */
export function RequireLogin({ userManager, children }: RequireLoginProps) {
  const auth = useAuth()
  const [isTokenRefused, setIsTokenRefused] = useState(false)
  /** Set once the user of this page is gone. The page then stays closed, even if someone else signs in. */
  const [closed, setClosed] = useState<'inAnotherTab' | 'signingOut' | 'signOutFailed'>()
  /** Kept for another try, because signing out removes it from the browser first. */
  const idToken = useRef<string>(undefined)
  const userId = auth.user?.profile.sub

  useEffect(() => {
    setLogin({
      accessToken: () => accessToken(userManager),
      onRefused: () => setIsTokenRefused(true),
    })
    return userManager.events.addUserLoaded(() => setIsTokenRefused(false))
  }, [userManager])

  useEffect(() => {
    if (!userId) return

    async function followOtherTabs() {
      const stored = await userManager.getUser()
      if (stored && stored.profile.sub === userId) {
        // Goes on with the token that the other tab has renewed. An expired one would count as signed out.
        if (!stored.expired) await userManager.getUser(true)
      } else {
        setClosed((current) => current ?? 'inAnotherTab')
        userManager.stopSilentRenew()
      }
    }

    // The browser sends this event only to the tabs that did not make the change.
    const listener = () => void followOtherTabs()
    window.addEventListener('storage', listener)
    return () => window.removeEventListener('storage', listener)
  }, [userManager, userId])

  async function signOut() {
    idToken.current ??= auth.user?.id_token
    setClosed('signingOut')
    await userManager.removeUser()
    try {
      // Otherwise the browser could leave the app for an address that does not answer.
      const response = await fetch(userManager.settings.metadataUrl, {
        cache: 'no-store',
        signal: AbortSignal.timeout(LOGIN_SERVER_TIMEOUT_MS),
      })
      if (!response.ok) throw new Error(`Unexpected ${response.status} response from the login server`)
      await userManager.signoutRedirect({ id_token_hint: idToken.current })
    } catch (cause) {
      console.error(cause)
      setClosed('signOutFailed')
    }
  }

  if (closed === 'signingOut') return <p role="status">Signing you out…</p>
  if (closed === 'signOutFailed') {
    return (
      <main>
        <p role="alert">
          You may still be signed in on the login server, because it could not be reached.
        </p>
        <button type="button" onClick={() => void signOut()}>
          Try signing out again
        </button>
      </main>
    )
  }
  if (closed === 'inAnotherTab') {
    return (
      <main>
        <SessionEnded />
      </main>
    )
  }
  if (!auth.isAuthenticated) return <SignIn />
  return (
    <>
      <header>
        <span>{auth.user?.profile.preferred_username}</span>
        <button type="button" onClick={() => void signOut()}>
          Sign out
        </button>
      </header>
      {(isTokenRefused || isRefusal(auth.error)) && <SessionEnded />}
      {children}
    </>
  )
}
