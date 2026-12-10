import { render } from '@testing-library/react'
import { StrictMode } from 'react'
import { MemoryRouter } from 'react-router'
import { vi } from 'vitest'
import App from '../App'
import { saveSession } from '../auth/session'

// Helpers shared by the component tests of the frontend (HE-184 and the frontend tasks after it).

export const IN_ONE_HOUR = new Date(Date.now() + 3_600_000).toISOString()

/** A fetch response with a JSON body. */
export function json(status, body) {
  return { ok: status >= 200 && status < 300, status, json: () => Promise.resolve(body) }
}

/**
 * Stubs fetch: each URL of `responses` answers with its response (or with what its function
 * returns). The status of the backend answers UP unless given. Any other URL fails the test, so an
 * unexpected call never passes unnoticed.
 */
export function stubApi(responses = {}) {
  vi.stubGlobal(
    'fetch',
    vi.fn((url, request) => {
      if (Object.hasOwn(responses, url)) {
        const response = responses[url]
        return Promise.resolve(typeof response === 'function' ? response(request) : response)
      }
      if (url === '/api/status') {
        return Promise.resolve(json(200, { status: 'UP' }))
      }
      return Promise.reject(new Error(`Unexpected call to ${url}`))
    }),
  )
}

/** A session of a user with this role, as after logging in. */
export function loggedInAs(role, accessToken = `token-of-${role}`) {
  saveSession({ accessToken, expiresAt: IN_ONE_HOUR, email: 'user@example.test', role })
}

/** Renders the app at this path, in StrictMode as main.jsx does. */
export function renderAt(path) {
  return render(
    <StrictMode>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </StrictMode>,
  )
}
