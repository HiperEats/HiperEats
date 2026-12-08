import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

const RITA = { id: 7, email: 'rita@example.test', name: 'Rita Silva', role: 'COURIER', storeId: 1, active: true }
const TIAGO = { id: 8, email: 'tiago@example.test', name: null, role: 'TECHNICIAN', storeId: 1, active: false }
const SOFIA = { id: 1, email: 'sofia@example.test', name: 'Sofia', role: 'ADMIN', storeId: null, active: true }

/** The PATCH requests sent to the API, as { url, body }. */
function patches() {
  return fetch.mock.calls
    .filter(([, request]) => request?.method === 'PATCH')
    .map(([url, request]) => ({ url, body: JSON.parse(request.body) }))
}

function rowOf(email) {
  return screen.getByRole('row', { name: new RegExp(email) })
}

async function openAccounts(responses = {}) {
  stubApi({ '/api/v1/users': json(200, [SOFIA, RITA, TIAGO]), '/api/v1/stores': json(200, []), ...responses })
  loggedInAs('ADMIN')
  renderAt('/accounts')
  await screen.findByRole('row', { name: /rita@example.test/ })
}

describe('AccountsPage (HE-182)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when it opens, lists each account with its email, role and status', async () => {
    await openAccounts()

    expect(within(rowOf('rita@example.test')).getByText('Courier')).toBeInTheDocument()
    expect(within(rowOf('rita@example.test')).getByText('Active')).toBeInTheDocument()
    expect(within(rowOf('tiago@example.test')).getByText('Technician')).toBeInTheDocument()
    expect(within(rowOf('tiago@example.test')).getByText('Inactive')).toBeInTheDocument()
    expect(within(rowOf('sofia@example.test')).getByText('Admin')).toBeInTheDocument()
  })

  it('when "Deactivate" is clicked, asks for confirmation before changing anything', async () => {
    await openAccounts()

    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Deactivate' }))

    expect(within(rowOf('rita@example.test')).getByText('Deactivate rita@example.test?')).toBeInTheDocument()
    expect(patches()).toEqual([])
  })

  it('when the confirmation is cancelled, nothing changes', async () => {
    await openAccounts()

    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Deactivate' }))
    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Cancel' }))

    expect(patches()).toEqual([])
    expect(within(rowOf('rita@example.test')).getByText('Active')).toBeInTheDocument()
    expect(within(rowOf('rita@example.test')).getByRole('button', { name: 'Deactivate' })).toBeInTheDocument()
  })

  it('when the deactivation is confirmed, the account is deactivated and the list shows it', async () => {
    await openAccounts({ '/api/v1/users/7': json(200, { ...RITA, active: false }) })

    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Deactivate' }))
    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Confirm' }))

    expect(await within(rowOf('rita@example.test')).findByText('Inactive')).toBeInTheDocument()
    expect(within(rowOf('rita@example.test')).getByRole('button', { name: 'Activate' })).toBeInTheDocument()
    expect(patches()).toEqual([{ url: '/api/v1/users/7', body: { active: false } }])
  })

  it('when an inactive account is activated, the list shows it active again', async () => {
    await openAccounts({ '/api/v1/users/8': json(200, { ...TIAGO, active: true }) })

    fireEvent.click(within(rowOf('tiago@example.test')).getByRole('button', { name: 'Activate' }))
    fireEvent.click(within(rowOf('tiago@example.test')).getByRole('button', { name: 'Confirm' }))

    expect(await within(rowOf('tiago@example.test')).findByText('Active')).toBeInTheDocument()
    expect(patches()).toEqual([{ url: '/api/v1/users/8', body: { active: true } }])
  })

  it.each(['An admin cannot deactivate their own account', 'The last active admin cannot be deactivated'])(
    'when the API refuses the change (%s), shows its message and the account stays as it was',
    async (detail) => {
      await openAccounts({ '/api/v1/users/1': json(422, { status: 422, detail }) })

      fireEvent.click(within(rowOf('sofia@example.test')).getByRole('button', { name: 'Deactivate' }))
      fireEvent.click(within(rowOf('sofia@example.test')).getByRole('button', { name: 'Confirm' }))

      expect(await screen.findByRole('alert')).toHaveTextContent(detail)
      expect(within(rowOf('sofia@example.test')).getByText('Active')).toBeInTheDocument()
    },
  )

  it('when the change cannot reach the backend, says so and the account stays as it was', async () => {
    await openAccounts({
      '/api/v1/users/7': () => {
        throw new TypeError('Failed to fetch')
      },
    })

    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Deactivate' }))
    fireEvent.click(within(rowOf('rita@example.test')).getByRole('button', { name: 'Confirm' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The account could not be changed. Try again.')
    expect(within(rowOf('rita@example.test')).getByText('Active')).toBeInTheDocument()
  })

  it('when the list cannot be loaded, says so', async () => {
    stubApi({ '/api/v1/users': json(500, { status: 500 }), '/api/v1/stores': json(200, []) })
    loggedInAs('ADMIN')
    renderAt('/accounts')

    expect(await screen.findByRole('alert')).toHaveTextContent('The accounts could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ '/api/v1/users': json(401, { status: 401 }), '/api/v1/stores': json(401, { status: 401 }) })
    loggedInAs('ADMIN')
    renderAt('/accounts')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it('when the list is loaded, calls the API with the token of the admin', async () => {
    await openAccounts()

    const [url, request] = fetch.mock.calls.find(([calledUrl]) => calledUrl === '/api/v1/users')
    expect(url).toBe('/api/v1/users')
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-ADMIN')
  })
})
