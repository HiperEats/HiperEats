import { afterEach, describe, expect, it } from 'vitest'
import { clearSession, loadSession, saveSession } from './session'

const rita = {
  accessToken: 'token-of-rita',
  expiresAt: '2026-12-01T18:00:00Z',
  email: 'rita@example.test',
  role: 'COURIER',
}

describe('session', () => {
  afterEach(() => {
    sessionStorage.clear()
  })

  it('when a session is saved, it is loaded back until it expires', () => {
    saveSession(rita)

    expect(loadSession(Date.parse('2026-12-01T17:59:59Z'))).toEqual(rita)
  })

  it('when the token has expired, there is no session and it is removed', () => {
    saveSession(rita)

    expect(loadSession(Date.parse('2026-12-01T18:00:00Z'))).toBeNull()
    expect(sessionStorage.length).toBe(0)
  })

  it('when the session is cleared, there is no session', () => {
    saveSession(rita)

    clearSession()

    expect(loadSession(Date.parse('2026-12-01T17:00:00Z'))).toBeNull()
  })

  it('when nothing or something unreadable is stored, there is no session', () => {
    expect(loadSession()).toBeNull()

    sessionStorage.setItem('hipereats.session', 'not json')

    expect(loadSession()).toBeNull()
  })

  it('keeps the session only in the storage of the browser tab, not in localStorage', () => {
    saveSession(rita)

    expect(localStorage.length).toBe(0)
    expect(sessionStorage.length).toBe(1)
  })
})
