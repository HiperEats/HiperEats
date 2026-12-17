import { ArrowRight, LockKeyhole, Mail } from 'lucide-react'
import { Brand } from '../components/UI'
import './LoginPage.css'
import { useState } from 'react'
import { Navigate, useNavigate } from 'react-router'
import { useAuth } from '../auth/authContext'
import BackendStatus from '../components/BackendStatus'
import { homeOf } from '../roles'

/**
 * Logging in (HE-184, API of HE-28). On success the user lands on the home page of their role; on
 * failure the message of the backend is shown and the user stays here.
 */
export default function LoginPage() {
  const { session, logIn } = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  if (session) {
    return <Navigate to={homeOf(session.role)} replace />
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    if (!email.trim() || !password) {
      setError('Enter your email and password.')
      return
    }
    setError(null)
    setBusy(true)
    try {
      const newSession = await logIn(email.trim(), password)
      navigate(homeOf(newSession.role), { replace: true })
    } catch (failure) {
      setError(failure.message)
      setBusy(false)
    }
  }

  return (
    <main className="login">
      <div className="login-scene">
        <Brand />
        <img className="login-city" src="/delivery.svg" alt="" />
      </div>
      <div className="login-access">
        <div className="login-content">
          <form onSubmit={submit} noValidate>
            <header>
              <span className="login-kicker">Fleet management</span>
              <h2>Log in</h2>
              <p>Access your HiperEats workspace.</p>
            </header>
            <label htmlFor="login-email">Email</label>
            <div className="login-field">
              <Mail aria-hidden="true" />
              <input
                placeholder="name@example.com"
                id="login-email"
                type="email"
                autoComplete="username"
                required
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                data-testid="login-email"
              />
            </div>
            <label htmlFor="login-password">Password</label>
            <div className="login-field">
              <LockKeyhole aria-hidden="true" />
              <input
                placeholder="Enter your password"
                id="login-password"
                type="password"
                autoComplete="current-password"
                required
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                data-testid="login-password"
              />
            </div>
            {error && (
              <p role="alert" className="error" data-testid="login-error">
                {error}
              </p>
            )}
            <button type="submit" disabled={busy} data-testid="login-submit">
              Log in <ArrowRight aria-hidden="true" />
            </button>
          </form>
          <BackendStatus />
        </div>
      </div>
    </main>
  )
}
