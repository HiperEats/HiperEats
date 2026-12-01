import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { apiFetch } from './api/client'
import { loadSession, saveSession } from './auth/session'

const IN_ONE_HOUR = new Date(Date.now() + 3_600_000).toISOString()

/** The home page and the only menu entry of each role (HE-184). */
const ROLES = [
  { role: 'ADMIN', home: '/accounts', page: 'Accounts' },
  { role: 'OPERATOR', home: '/scooters', page: 'Scooters' },
  { role: 'COURIER', home: '/available-scooters', page: 'Available scooters' },
  { role: 'TECHNICIAN', home: '/tickets', page: 'Tickets' },
  { role: 'CHAIN_MANAGER', home: '/reports', page: 'Reports' },
]

function json(status, body) {
  return { ok: status >= 200 && status < 300, status, json: () => Promise.resolve(body) }
}

/** Answers the log-in with this response; the status of the backend is always up. */
function stubApi(logInResponse) {
  vi.stubGlobal('fetch', vi.fn((url) => {
    if (url === '/api/v1/sessions') {
      return Promise.resolve(logInResponse)
    }
    if (url === '/api/status') {
      return Promise.resolve(json(200, { status: 'UP' }))
    }
    return Promise.resolve(json(401, { status: 401 }))
  }))
}

function loggedInAs(role) {
  saveSession({ accessToken: `token-of-${role}`, expiresAt: IN_ONE_HOUR, email: 'user@example.test', role })
}

function renderAt(path) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

function logInWith(email, password) {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: password } })
  fireEvent.click(screen.getByRole('button', { name: 'Log in' }))
}

function menuEntries() {
  return within(screen.getByRole('navigation', { name: 'Main' }))
    .getAllByRole('link').map((link) => link.textContent)
}

describe('App', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('log-in page', () => {
    it('asks for the email and the password, both required', () => {
      stubApi(json(500, {}))
      renderAt('/login')

      expect(screen.getByLabelText('Email')).toBeRequired()
      expect(screen.getByLabelText('Email')).toHaveAttribute('type', 'email')
      expect(screen.getByLabelText('Password')).toBeRequired()
      expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password')
    })

    it('when a field is empty, asks for both and does not call the API', () => {
      stubApi(json(500, {}))
      renderAt('/login')

      logInWith('rita@example.test', '')

      expect(screen.getByRole('alert')).toHaveTextContent('Enter your email and password.')
      expect(fetch).not.toHaveBeenCalledWith('/api/v1/sessions', expect.anything())
    })

    it.each(ROLES)('when the password of a user with role $role is right, lands on $page', async ({ role, page }) => {
      stubApi(json(200, {
        accessToken: 'token', tokenType: 'Bearer', expiresAt: IN_ONE_HOUR, email: 'user@example.test', role,
      }))
      renderAt('/login')

      logInWith('user@example.test', 'Secret-123')

      expect(await screen.findByRole('heading', { name: page })).toBeInTheDocument()
      expect(loadSession().role).toBe(role)
    })

    it('when the password is wrong, shows the message of the backend and stays on the page', async () => {
      stubApi(json(401, { status: 401, detail: 'Wrong email or password' }))
      renderAt('/login')

      logInWith('rita@example.test', 'wrong')

      expect(await screen.findByRole('alert')).toHaveTextContent('Wrong email or password')
      expect(screen.getByRole('button', { name: 'Log in' })).toBeEnabled()
      expect(loadSession()).toBeNull()
    })

    it('when the account is deactivated, says so (only after the right password, HE-36)', async () => {
      stubApi(json(401, { status: 401, detail: 'This account has been deactivated' }))
      renderAt('/login')

      logInWith('rita@example.test', 'Secret-123')

      expect(await screen.findByRole('alert')).toHaveTextContent('This account has been deactivated')
    })

    it('when Keycloak is down, says that logging in is not available right now', async () => {
      stubApi(json(503, { status: 503, detail: 'Logging in is not available right now. Try again in a few seconds.' }))
      renderAt('/login')

      logInWith('rita@example.test', 'Secret-123')

      expect(await screen.findByRole('alert'))
        .toHaveTextContent('Logging in is not available right now. Try again in a few seconds.')
    })

    it('shows whether the backend can be reached', async () => {
      stubApi(json(500, {}))
      renderAt('/login')

      expect(await screen.findByText('Backend is up')).toBeInTheDocument()
    })

    it('when the user is already logged in, goes to the home page of the role', () => {
      stubApi(json(500, {}))
      loggedInAs('COURIER')
      renderAt('/login')

      expect(screen.getByRole('heading', { name: 'Available scooters' })).toBeInTheDocument()
    })
  })

  describe('pages and menus', () => {
    it.each(ROLES)('a user with role $role sees only the menu entry $page', ({ role, page }) => {
      stubApi(json(500, {}))
      loggedInAs(role)
      renderAt('/')

      expect(menuEntries()).toEqual([page])
      expect(screen.getByRole('heading', { name: page })).toBeInTheDocument()
    })

    it('when nobody is logged in, a page sends the user to the log-in page', () => {
      stubApi(json(500, {}))
      renderAt('/accounts')

      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })

    it('when a user opens the page of another role, shows the forbidden page', () => {
      stubApi(json(500, {}))
      loggedInAs('COURIER')
      renderAt('/accounts')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(screen.queryByRole('heading', { name: 'Accounts' })).not.toBeInTheDocument()
    })

    it('when the path is unknown, goes to the home page of the role', () => {
      stubApi(json(500, {}))
      loggedInAs('ADMIN')
      renderAt('/no-such-page')

      expect(screen.getByRole('heading', { name: 'Accounts' })).toBeInTheDocument()
    })

    it('shows who is logged in', () => {
      stubApi(json(500, {}))
      loggedInAs('ADMIN')
      renderAt('/accounts')

      expect(screen.getByTestId('current-user')).toHaveTextContent('user@example.test')
    })
  })

  describe('leaving the session', () => {
    it('"Log out" clears the token and goes back to the log-in page', () => {
      stubApi(json(500, {}))
      loggedInAs('ADMIN')
      renderAt('/accounts')

      fireEvent.click(screen.getByRole('button', { name: 'Log out' }))

      expect(loadSession()).toBeNull()
      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })

    it('when an API call answers 401, clears the token and goes back to the log-in page', async () => {
      stubApi(json(500, {}))
      loggedInAs('ADMIN')
      renderAt('/accounts')

      await act(() => apiFetch('/api/v1/users'))

      expect(loadSession()).toBeNull()
      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })
  })
})
