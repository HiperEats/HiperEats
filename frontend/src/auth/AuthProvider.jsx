import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { logIn as requestLogIn, setUnauthorizedHandler } from '../api/client'
import { AuthContext } from './authContext'
import { clearSession, loadSession } from './session'

/**
 * Keeps the session of the logged-in user (HE-184) and sends the user back to the log-in page when
 * they log out or when the API answers 401.
 */
export default function AuthProvider({ children }) {
  const [session, setSession] = useState(() => loadSession())
  const navigate = useNavigate()

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setSession(null)
      navigate('/login', { replace: true })
    })
    return () => setUnauthorizedHandler(() => {})
  }, [navigate])

  const logIn = useCallback(async (email, password) => {
    const newSession = await requestLogIn(email, password)
    setSession(newSession)
    return newSession
  }, [])

  const logOut = useCallback(() => {
    clearSession()
    setSession(null)
    navigate('/login', { replace: true })
  }, [navigate])

  const value = useMemo(() => ({ session, logIn, logOut }), [session, logIn, logOut])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
