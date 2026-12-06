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
 * fetch with the access token of the session, sent only to the API (/api/...), never to another
 * site. A 401 means the token is no longer accepted (expired, or the account was deactivated): the
 * session is cleared and the handler called, unless another log-in replaced the token meanwhile.
 */
export async function apiFetch(path, options = {}) {
  const headers = new Headers(options.headers)
  const token = path.startsWith('/api/') ? loadSession()?.accessToken : undefined
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  const response = await fetch(path, { ...options, headers })
  if (response.status === 401 && loadSession()?.accessToken === token) {
    clearSession()
    onUnauthorized()
  }
  return response
}

/** Sends a body as JSON, with the token, for example PATCH /api/v1/users/7 with {active: false}. */
export function sendJson(path, method, body) {
  return apiFetch(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

/**
 * The message to show for an error answer: the detail of the backend's ProblemDetail (which names
 * the business rule, when one applies), or the fallback when there is none.
 */
export async function problemMessage(response, fallback) {
  try {
    const problem = await response.json()
    if (problem?.detail) {
      return problem.detail
    }
  } catch {
    // no readable body: use the fallback
  }
  return fallback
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
    throw new Error(await problemMessage(response, response.status === 401 ? WRONG_CREDENTIALS : UNAVAILABLE))
  }
  const body = await response.json()
  const session = { accessToken: body.accessToken, expiresAt: body.expiresAt, email: body.email, role: body.role }
  saveSession(session)
  return session
}
