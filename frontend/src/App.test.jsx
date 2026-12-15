import { act, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiFetch } from './api/client'
import { loadSession } from './auth/session'
import { IN_ONE_HOUR, json, loggedInAs, renderAt, stubApi } from './test/helpers'

/**
 * The home page and the menu entries of each role (HE-184; "Register scooter" from HE-179; the
 * fleet state of HE-61 and the tickets of HE-62 are shared by two roles; the courier's shift, HE-214;
 * the courier's use, HE-34; the courier's trips, HE-39; the charges to the chain, HE-205, and the
 * technology metrics of HE-485, for the chain manager and the admin).
 */
const ROLES = [
  {
    role: 'ADMIN',
    page: 'Accounts',
    menu: ['Accounts', 'Platform health', 'Reports', 'Charges', 'Technology metrics'],
  },
  {
    role: 'OPERATOR',
    page: 'Scooters',
    menu: [
      'Scooters',
      'Register scooter',
      'Register store',
      'Fleet state',
      'Maintenance tickets',
      'Tickets',
      'Unlock commands',
    ],
  },
  {
    role: 'COURIER',
    page: 'Available scooters',
    menu: ['Available scooters', 'My use', 'My shift', 'My trips'],
  },
  { role: 'TECHNICIAN', page: 'Tickets', menu: ['Fleet state', 'Tickets', 'Unlock commands'] },
  { role: 'CHAIN_MANAGER', page: 'Reports', menu: ['Reports', 'Charges', 'Rules of use', 'Technology metrics'] },
]

function logInWith(email, password) {
  fireEvent.change(screen.getByLabelText('Email'), { target: { value: email } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: password } })
  fireEvent.click(screen.getByRole('button', { name: 'Log in' }))
}

function menuEntries() {
  return within(screen.getByRole('navigation', { name: 'Main' }))
    .queryAllByRole('link')
    .map((link) => link.textContent)
}

describe('App', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('log-in page', () => {
    it('when it opens, asks for the email and the password, both required', () => {
      stubApi()
      renderAt('/login')

      expect(screen.getByLabelText('Email')).toBeRequired()
      expect(screen.getByLabelText('Email')).toHaveAttribute('type', 'email')
      expect(screen.getByLabelText('Password')).toBeRequired()
      expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password')
    })

    it.each([
      { email: '', password: 'Secret-123', missing: 'the email' },
      { email: '   ', password: 'Secret-123', missing: 'only spaces as the email' },
      { email: 'rita@example.test', password: '', missing: 'the password' },
    ])('when $missing is missing, asks for both and does not call the API', ({ email, password }) => {
      stubApi()
      renderAt('/login')

      logInWith(email, password)

      expect(screen.getByRole('alert')).toHaveTextContent('Enter your email and password.')
      expect(fetch).not.toHaveBeenCalledWith('/api/v1/sessions', expect.anything())
    })

    it.each(ROLES)('when the password of a user with role $role is right, lands on $page', async ({ role, page }) => {
      stubApi({
        '/api/v1/sessions': json(200, {
          accessToken: 'token',
          tokenType: 'Bearer',
          expiresAt: IN_ONE_HOUR,
          email: 'user@example.test',
          role,
        }),
      })
      renderAt('/login')

      logInWith('user@example.test', 'Secret-123')

      expect(await screen.findByRole('heading', { name: page })).toBeInTheDocument()
      expect(loadSession().role).toBe(role)
    })

    it('when the form is sent twice while logging in, logs in only once', async () => {
      let answer
      stubApi({
        '/api/v1/sessions': () =>
          new Promise((resolve) => {
            answer = resolve
          }),
      })
      renderAt('/login')

      logInWith('rita@example.test', 'Secret-123')
      const button = screen.getByRole('button', { name: 'Log in' })
      expect(button).toBeDisabled()
      fireEvent.submit(button.closest('form'))
      await act(async () => answer(json(401, { status: 401, detail: 'Wrong email or password' })))

      expect(fetch.mock.calls.filter(([url]) => url === '/api/v1/sessions')).toHaveLength(1)
    })

    it('when the password is wrong, shows the message of the backend and stays on the page', async () => {
      stubApi({ '/api/v1/sessions': json(401, { status: 401, detail: 'Wrong email or password' }) })
      renderAt('/login')

      logInWith('rita@example.test', 'wrong')

      expect(await screen.findByRole('alert')).toHaveTextContent('Wrong email or password')
      expect(screen.getByRole('button', { name: 'Log in' })).toBeEnabled()
      expect(loadSession()).toBeNull()
    })

    it('when the account is deactivated, says so (only after the right password, HE-36)', async () => {
      stubApi({ '/api/v1/sessions': json(401, { status: 401, detail: 'This account has been deactivated' }) })
      renderAt('/login')

      logInWith('rita@example.test', 'Secret-123')

      expect(await screen.findByRole('alert')).toHaveTextContent('This account has been deactivated')
    })

    it('when Keycloak is down, says that logging in is not available right now', async () => {
      stubApi({
        '/api/v1/sessions': json(503, {
          status: 503,
          detail: 'Logging in is not available right now. Try again in a few seconds.',
        }),
      })
      renderAt('/login')

      logInWith('rita@example.test', 'Secret-123')

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'Logging in is not available right now. Try again in a few seconds.',
      )
    })

    it('when it opens, shows whether the backend can be reached', async () => {
      stubApi()
      renderAt('/login')

      expect(await screen.findByText('Backend is up')).toBeInTheDocument()
    })

    it('when the user is already logged in, goes to the home page of the role', () => {
      stubApi()
      loggedInAs('COURIER')
      renderAt('/login')

      expect(screen.getByRole('heading', { name: 'Available scooters' })).toBeInTheDocument()
    })
  })

  describe('pages and menus', () => {
    it.each(ROLES)(
      'when a user with role $role is logged in, the menu has only the pages of the role',
      ({ role, page, menu }) => {
        stubApi()
        loggedInAs(role)
        renderAt('/')

        expect(menuEntries()).toEqual(menu)
        expect(screen.getByRole('heading', { name: page })).toBeInTheDocument()
      },
    )

    it('when nobody is logged in, a page sends the user to the log-in page', () => {
      stubApi()
      renderAt('/accounts')

      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })

    it('when a user opens the page of another role, shows the forbidden page', () => {
      stubApi()
      loggedInAs('COURIER')
      renderAt('/accounts')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(screen.queryByRole('heading', { name: 'Accounts' })).not.toBeInTheDocument()
    })

    it('when the role is unknown, shows an empty menu and the forbidden page', () => {
      stubApi()
      loggedInAs('PILOT')
      renderAt('/')

      expect(menuEntries()).toEqual([])
      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
    })

    it('when the path is unknown, goes to the home page of the role', () => {
      stubApi()
      loggedInAs('ADMIN')
      renderAt('/no-such-page')

      expect(screen.getByRole('heading', { name: 'Accounts' })).toBeInTheDocument()
    })

    it('when a user is logged in, the header says who', () => {
      stubApi()
      loggedInAs('ADMIN')
      renderAt('/accounts')

      expect(screen.getByTestId('current-user')).toHaveTextContent('Logged in as user@example.test')
    })
  })

  describe('leaving the session', () => {
    it('when the user clicks "Log out", clears the token and goes back to the log-in page', () => {
      stubApi()
      loggedInAs('ADMIN')
      renderAt('/accounts')

      fireEvent.click(screen.getByRole('button', { name: 'Log out' }))

      expect(loadSession()).toBeNull()
      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })

    it('when an API call answers 401, clears the token and goes back to the log-in page', async () => {
      stubApi({ '/api/v1/users': json(401, { status: 401 }) })
      loggedInAs('ADMIN')
      renderAt('/accounts')

      await act(() => apiFetch('/api/v1/users'))

      expect(loadSession()).toBeNull()
      expect(screen.getByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })
  })
})
