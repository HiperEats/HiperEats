import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { loadSession, saveSession } from '../auth/session'
import { apiFetch, logIn, setUnauthorizedHandler } from './client'

const IN_ONE_HOUR = new Date(Date.now() + 3_600_000).toISOString()

function jsonResponse(status, body) {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: () => Promise.resolve(body),
  }
}

describe('API client', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
    setUnauthorizedHandler(() => {})
  })

  describe('logIn', () => {
    it('when the password is right, keeps and returns the session', async () => {
      fetch.mockResolvedValue(jsonResponse(200, {
        accessToken: 'token-of-rita',
        tokenType: 'Bearer',
        expiresAt: IN_ONE_HOUR,
        email: 'rita@example.test',
        role: 'COURIER',
      }))

      const session = await logIn('rita@example.test', 'Secret-123')

      expect(session).toEqual({
        accessToken: 'token-of-rita', expiresAt: IN_ONE_HOUR, email: 'rita@example.test', role: 'COURIER',
      })
      expect(loadSession()).toEqual(session)
      const [url, request] = fetch.mock.calls[0]
      expect(url).toBe('/api/v1/sessions')
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ email: 'rita@example.test', password: 'Secret-123' })
    })

    it('when the backend refuses the log-in, fails with its message and keeps no session', async () => {
      fetch.mockResolvedValue(jsonResponse(401, { status: 401, detail: 'This account has been deactivated' }))

      await expect(logIn('rita@example.test', 'Secret-123')).rejects.toThrow('This account has been deactivated')
      expect(loadSession()).toBeNull()
    })

    it('when Keycloak is down (503), fails with the message of the backend', async () => {
      fetch.mockResolvedValue(jsonResponse(503, {
        status: 503, detail: 'Logging in is not available right now. Try again in a few seconds.',
      }))

      await expect(logIn('rita@example.test', 'Secret-123'))
        .rejects.toThrow('Logging in is not available right now. Try again in a few seconds.')
    })

    it('when a 401 has no readable message, says that the email or password is wrong', async () => {
      fetch.mockResolvedValue({ ok: false, status: 401, json: () => Promise.reject(new Error('no body')) })

      await expect(logIn('rita@example.test', 'wrong')).rejects.toThrow('Wrong email or password')
    })

    it('when another error has no readable message, says that logging in is not available', async () => {
      fetch.mockResolvedValue({ ok: false, status: 502, json: () => Promise.reject(new Error('no body')) })

      await expect(logIn('rita@example.test', 'Secret-123'))
        .rejects.toThrow('Logging in is not available right now. Try again in a few seconds.')
    })

    it('when the backend cannot be reached, says that logging in is not available', async () => {
      fetch.mockRejectedValue(new TypeError('Failed to fetch'))

      await expect(logIn('rita@example.test', 'Secret-123'))
        .rejects.toThrow('Logging in is not available right now. Try again in a few seconds.')
    })
  })

  describe('apiFetch', () => {
    it('when the user is logged in, sends the token in every call', async () => {
      saveSession({ accessToken: 'token-of-rita', expiresAt: IN_ONE_HOUR, email: 'rita@example.test', role: 'COURIER' })
      fetch.mockResolvedValue(jsonResponse(200, []))

      await apiFetch('/api/v1/scooters', { headers: { Accept: 'application/json' } })

      const [url, request] = fetch.mock.calls[0]
      expect(url).toBe('/api/v1/scooters')
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-rita')
      expect(request.headers.get('Accept')).toBe('application/json')
    })

    it('when nobody is logged in, sends no token', async () => {
      fetch.mockResolvedValue(jsonResponse(401, {}))

      await apiFetch('/api/v1/scooters')

      expect(fetch.mock.calls[0][1].headers.has('Authorization')).toBe(false)
    })

    it('when the API answers 401, clears the session and calls the handler', async () => {
      saveSession({ accessToken: 'old-token', expiresAt: IN_ONE_HOUR, email: 'rita@example.test', role: 'COURIER' })
      const unauthorized = vi.fn()
      setUnauthorizedHandler(unauthorized)
      fetch.mockResolvedValue(jsonResponse(401, { status: 401 }))

      const response = await apiFetch('/api/v1/scooters')

      expect(response.status).toBe(401)
      expect(loadSession()).toBeNull()
      expect(unauthorized).toHaveBeenCalledOnce()
    })

    it('when the API answers 403, keeps the session', async () => {
      saveSession({ accessToken: 'token-of-rita', expiresAt: IN_ONE_HOUR, email: 'rita@example.test', role: 'COURIER' })
      const unauthorized = vi.fn()
      setUnauthorizedHandler(unauthorized)
      fetch.mockResolvedValue(jsonResponse(403, { status: 403 }))

      await apiFetch('/api/v1/users')

      expect(loadSession()).not.toBeNull()
      expect(unauthorized).not.toHaveBeenCalled()
    })
  })
})
