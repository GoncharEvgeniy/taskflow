import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { AuthProvider } from 'react-oidc-context'
import './index.css'
import App from './App.tsx'
import { RequireLogin, SignInFailed } from './auth/RequireLogin'
import { createUserManager } from './auth/userManager'

const root = createRoot(document.getElementById('root')!)

async function start() {
  try {
    const userManager = await createUserManager()
    // Outside App, because its router changes the address before the login code in it has been read.
    root.render(
      <StrictMode>
        <AuthProvider
          userManager={userManager}
          onSigninCallback={() => window.history.replaceState(null, '', '/')}
        >
          <RequireLogin userManager={userManager}>
            <App />
          </RequireLogin>
        </AuthProvider>
      </StrictMode>,
    )
  } catch (cause) {
    console.error(cause)
    root.render(<SignInFailed onRetry={() => void start()} />)
  }
}

void start()
