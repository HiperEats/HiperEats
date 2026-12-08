import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { loadSession, saveSession } from '../auth/session'
import { IN_ONE_HOUR, json } from '../test/helpers'
import { apiFetch, logIn, problemMessage, sendJson, setUnauthorizedHandler } from './client'

function sessionWith(accessToken) {
  return { accessToken, expiresAt: IN_ONE_HOUR, email: 'rita@example.test', role: 'COURIER' }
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
      fetch.mockResolvedValue(
        json(200, {
          accessToken: 'token-of-rita',
          tokenType: 'Bearer',
          expiresAt: IN_ONE_HOUR,
          email: 'rita@example.test',
          role: 'COURIER',
        }),
      )

      const session = await logIn('rita@example.test', 'Secret-123')

      expect(session).toEqual(sessionWith('token-of-rita'))
      expect(loadSession()).toEqual(session)
      const [url, request] = fetch.mock.calls[0]
      expect(url).toBe('/api/v1/sessions')
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ email: 'rita@example.test', password: 'Secret-123' })
    })

    it('when the backend refuses the log-in, fails with its message and keeps no session', async () => {
      fetch.mockResolvedValue(json(401, { status: 401, detail: 'This account has been deactivated' }))

      await expect(logIn('rita@example.test', 'Secret-123')).rejects.toThrow('This account has been deactivated')
      expect(loadSession()).toBeNull()
    })

    it('when Keycloak is down (503), fails with the message of the backend', async () => {
      fetch.mockResolvedValue(
        json(503, {
          status: 503,
          detail: 'Logging in is not available right now. Try again in a few seconds.',
        }),
      )

      await expect(logIn('rita@example.test', 'Secret-123')).rejects.toThrow(
        'Logging in is not available right now. Try again in a few seconds.',
      )
    })

    it('when a 401 has no readable message, says that the email or password is wrong', async () => {
      fetch.mockResolvedValue({ ok: false, status: 401, json: () => Promise.reject(new Error('no body')) })

      await expect(logIn('rita@example.test', 'wrong')).rejects.toThrow('Wrong email or password')
    })

    it('when another error has no readable message, says that logging in is not available', async () => {
      fetch.mockResolvedValue({ ok: false, status: 502, json: () => Promise.reject(new Error('no body')) })

      await expect(logIn('rita@example.test', 'Secret-123')).rejects.toThrow(
        'Logging in is not available right now. Try again in a few seconds.',
      )
    })

    it('when the backend cannot be reached, says that logging in is not available', async () => {
      fetch.mockRejectedValue(new TypeError('Failed to fetch'))

      await expect(logIn('rita@example.test', 'Secret-123')).rejects.toThrow(
        'Logging in is not available right now. Try again in a few seconds.',
      )
    })
  })

  describe('apiFetch', () => {
    it('when the user is logged in, sends the token in every call to the API', async () => {
      saveSession(sessionWith('token-of-rita'))
      fetch.mockResolvedValue(json(200, []))

      await apiFetch('/api/v1/scooters', { headers: { Accept: 'application/json' } })

      const [url, request] = fetch.mock.calls[0]
      expect(url).toBe('/api/v1/scooters')
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-rita')
      expect(request.headers.get('Accept')).toBe('application/json')
    })

    it('when the URL is not of the API, never sends the token', async () => {
      saveSession(sessionWith('token-of-rita'))
      fetch.mockResolvedValue(json(200, {}))

      await apiFetch('https://elsewhere.example.test/api/v1/scooters')
      await apiFetch('//elsewhere.example.test/api/v1/scooters')

      expect(fetch.mock.calls[0][1].headers.has('Authorization')).toBe(false)
      expect(fetch.mock.calls[1][1].headers.has('Authorization')).toBe(false)
    })

    it('when nobody is logged in, sends no token', async () => {
      fetch.mockResolvedValue(json(401, {}))

      await apiFetch('/api/v1/scooters')

      expect(fetch.mock.calls[0][1].headers.has('Authorization')).toBe(false)
    })

    it('when the API answers 401, clears the session and calls the handler', async () => {
      saveSession(sessionWith('old-token'))
      const unauthorized = vi.fn()
      setUnauthorizedHandler(unauthorized)
      fetch.mockResolvedValue(json(401, { status: 401 }))

      const response = await apiFetch('/api/v1/scooters')

      expect(response.status).toBe(401)
      expect(loadSession()).toBeNull()
      expect(unauthorized).toHaveBeenCalledOnce()
    })

    it('when a 401 arrives for an old token after another log-in, keeps the new session', async () => {
      saveSession(sessionWith('old-token'))
      const unauthorized = vi.fn()
      setUnauthorizedHandler(unauthorized)
      let answer
      fetch.mockReturnValue(
        new Promise((resolve) => {
          answer = resolve
        }),
      )

      const request = apiFetch('/api/v1/scooters')
      saveSession(sessionWith('new-token'))
      answer(json(401, { status: 401 }))
      await request

      expect(loadSession().accessToken).toBe('new-token')
      expect(unauthorized).not.toHaveBeenCalled()
    })

    it('when the API answers 403, keeps the session', async () => {
      saveSession(sessionWith('token-of-rita'))
      const unauthorized = vi.fn()
      setUnauthorizedHandler(unauthorized)
      fetch.mockResolvedValue(json(403, { status: 403 }))

      await apiFetch('/api/v1/users')

      expect(loadSession()).not.toBeNull()
      expect(unauthorized).not.toHaveBeenCalled()
    })
  })

  describe('sendJson', () => {
    it('when a body is sent, sends it as JSON with the token', async () => {
      saveSession(sessionWith('token-of-sofia'))
      fetch.mockResolvedValue(json(200, {}))

      await sendJson('/api/v1/users/7', 'PATCH', { active: false })

      const [url, request] = fetch.mock.calls[0]
      expect(url).toBe('/api/v1/users/7')
      expect(request.method).toBe('PATCH')
      expect(request.headers.get('Content-Type')).toBe('application/json')
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-sofia')
      expect(JSON.parse(request.body)).toEqual({ active: false })
    })
  })

  describe('problemMessage', () => {
    it('when the answer is a ProblemDetail, gives its detail', async () => {
      const message = await problemMessage(json(409, { status: 409, detail: 'Scooter code already used' }), 'fallback')

      expect(message).toBe('Scooter code already used')
    })

    it('when the answer has no detail or no readable body, gives the fallback', async () => {
      const noDetail = await problemMessage(json(500, { status: 500 }), 'Something went wrong')
      const unreadable = await problemMessage(
        { ok: false, status: 502, json: () => Promise.reject(new Error('no body')) },
        'Something went wrong',
      )

      expect(noDetail).toBe('Something went wrong')
      expect(unreadable).toBe('Something went wrong')
    })
  })
})
