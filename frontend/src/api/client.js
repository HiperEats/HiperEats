import { clearSession, loadSession, saveSession } from '../auth/session'

// How the web UI calls the backend (HE-184). Paths are relative (/api/v1/...): Vite in
// development and nginx in Docker forward them to the backend.

const WRONG_CREDENTIALS = 'Wrong email or password'
const UNAVAILABLE = 'Logging in is not available right now. Try again in a few seconds.'

let onUnauthorized = () => {}

/** What to do when the API answers 401: the session is already cleared (set by AuthProvider). */
export function setUnauthorizedHandler(handler) {
  onUnauthorized = handler
}

/**
 * fetch with the access token of the session. A 401 means the token is no longer accepted
 * (expired, or the account was deactivated): the session is cleared and the handler called.
 */
export async function apiFetch(path, options = {}) {
  const headers = new Headers(options.headers)
  const session = loadSession()
  if (session) {
    headers.set('Authorization', `Bearer ${session.accessToken}`)
  }
  const response = await fetch(path, { ...options, headers })
  if (response.status === 401) {
    clearSession()
    onUnauthorized()
  }
  return response
}

/**
 * Logs in (HE-28) and keeps the session. On failure, throws an Error with the message to show:
 * the backend's own (wrong password, deactivated account, Keycloak down), or a general one.
 */
export async function logIn(email, password) {
  let response
  try {
    response = await fetch('/api/v1/sessions', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    })
  } catch {
    throw new Error(UNAVAILABLE)
  }
  if (!response.ok) {
    throw new Error(await messageOf(response))
  }
  const body = await response.json()
  const session = { accessToken: body.accessToken, expiresAt: body.expiresAt, email: body.email, role: body.role }
  saveSession(session)
  return session
}

/** The detail of the backend's ProblemDetail, or a general message when there is none. */
async function messageOf(response) {
  try {
    const problem = await response.json()
    if (problem?.detail) {
      return problem.detail
    }
  } catch {
    // no readable body: fall back to the general message below
  }
  return response.status === 401 ? WRONG_CREDENTIALS : UNAVAILABLE
}
