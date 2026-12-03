// The session of the logged-in user (HE-184): the access token from POST /api/v1/sessions, when
// it expires, the email and the role. It is kept in sessionStorage, so it lasts only while the
// browser tab is open, and it is ignored once the token has expired.

const KEY = 'hipereats.session'

export function saveSession(session) {
  sessionStorage.setItem(KEY, JSON.stringify(session))
}

export function clearSession() {
  sessionStorage.removeItem(KEY)
}

/** The session, or null when there is none, it cannot be read or its token has expired. */
export function loadSession(now = Date.now()) {
  let session
  try {
    session = JSON.parse(sessionStorage.getItem(KEY))
  } catch {
    return null
  }
  if (!session?.accessToken) {
    return null
  }
  if (!(Date.parse(session.expiresAt) > now)) {
    clearSession()
    return null
  }
  return session
}
