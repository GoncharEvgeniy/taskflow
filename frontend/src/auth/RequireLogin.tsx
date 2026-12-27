import { ErrorResponse, type UserManager } from 'oidc-client-ts'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useAuth, useAutoSignin } from 'react-oidc-context'
import { setLogin } from '../api/http'

/** Only this answer ends a session. A failed connection or an error inside the login server says nothing about it. */
function isRefusal(error: unknown) {
  return error instanceof ErrorResponse && error.error === 'invalid_grant'
}

/** The name of the key that the login server signed this token with. */
function keyId(token: string) {
  const header = token.split('.')[0].replaceAll('-', '+').replaceAll('_', '/')
  return (JSON.parse(atob(header)) as { kid?: string }).kid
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

/** Goes to the login page, once. A user who comes back from there without signing in can choose to go again. */
function SignIn({ isRestored }: { isRestored: boolean }) {
  const auth = useAuth()
  const { error } = useAutoSignin()

  if (error || isRestored) return <SignInFailed onRetry={() => void auth.signinRedirect()} />
  return <p role="status">Signing you in…</p>
}

/** Does not go to the login page by itself: a wrong setting would then send the browser round in circles. */
function SessionEnded() {
  const auth = useAuth()

  return (
    <section className="session-ended">
      <p role="alert">Your session has ended.</p>
      {auth.error?.source === 'signinRedirect' && <p role="alert">You could not be signed in.</p>}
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
  /** Set when the API or the login server refuses the login, until there is a new one. */
  const [isRefused, setIsRefused] = useState(false)
  /** Set once the user of this page is gone. The page then stays closed, even if someone else signs in. */
  const [closed, setClosed] = useState<'ended' | 'signingOut' | 'signOutFailed'>()
  /** Set when the Back button has brought back a page that was on its way to the login page. */
  const [isRestored, setIsRestored] = useState(false)
  /** Kept for another try, because signing out removes it from the browser first. */
  const idToken = useRef<string>(undefined)
  const userId = auth.user?.profile.sub
  const shownToken = auth.user?.access_token

  useEffect(() => {
    setLogin({
      accessToken: () => accessToken(userManager),
      onRefused: () => setIsRefused(true),
    })
    const stopLoaded = userManager.events.addUserLoaded(() => setIsRefused(false))
    const stopRenewError = userManager.events.addSilentRenewError((error) => {
      if (isRefusal(error)) setIsRefused(true)
    })
    return () => {
      stopLoaded()
      stopRenewError()
    }
  }, [userManager])

  useEffect(() => {
    if (!userId) return

    async function followOtherTabs() {
      const stored = await userManager.getUser()
      if (stored && stored.profile.sub === userId) {
        // Goes on with the token that the other tab has renewed. An expired one would count as signed out.
        if (!stored.expired && stored.access_token !== shownToken) await userManager.getUser(true)
      } else {
        setClosed((current) => current ?? 'ended')
        userManager.stopSilentRenew()
      }
    }

    // The browser sends this event only to the tabs that did not make the change.
    const onStorage = () => void followOtherTabs()
    // A page that the Back button brings back has missed those events.
    const onPageShow = ({ persisted }: PageTransitionEvent) => {
      if (persisted) void followOtherTabs()
    }
    window.addEventListener('storage', onStorage)
    window.addEventListener('pageshow', onPageShow)
    return () => {
      window.removeEventListener('storage', onStorage)
      window.removeEventListener('pageshow', onPageShow)
    }
  }, [userManager, userId, shownToken])

  useEffect(() => {
    if (userId) return

    // The Back button can also bring back a page that was leaving for the login server. It would wait for ever.
    const onPageShow = ({ persisted }: PageTransitionEvent) => {
      if (!persisted) return
      if (closed === 'signingOut') setClosed('ended')
      if (closed) return
      setIsRestored(true)
      // Opens the app if the user has signed in since then.
      void userManager.getUser(true)
    }
    window.addEventListener('pageshow', onPageShow)
    return () => window.removeEventListener('pageshow', onPageShow)
  }, [userManager, userId, closed])

  async function signOut() {
    idToken.current ??= auth.user?.id_token
    setClosed('signingOut')
    await userManager.removeUser()
    try {
      // Asks the login server first. Otherwise the browser could leave the app for an address that does not answer.
      const keys = await userManager.metadataService.getSigningKeys()
      const token = idToken.current
      const isKeyKnown = token && keys?.some(({ kid }) => kid === keyId(token))
      await userManager.signoutRedirect(
        isKeyKnown
          ? { id_token_hint: token }
          : // A login server that was set up again answers the old ID token with an error page. Without the token, it
            // leads back to the app, or asks first if there is a session after all.
            { extraQueryParams: { client_id: userManager.settings.client_id } },
      )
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
  if (closed === 'ended') {
    return (
      <main>
        <SessionEnded />
      </main>
    )
  }
  if (!auth.isAuthenticated) return <SignIn isRestored={isRestored} />
  return (
    <>
      <header>
        <span>{auth.user?.profile.preferred_username}</span>
        <button type="button" onClick={() => void signOut()}>
          Sign out
        </button>
      </header>
      {isRefused && <SessionEnded />}
      {children}
    </>
  )
}
