import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

const SOFIA = { id: 1, email: 'sofia@example.test', name: 'Sofia', role: 'ADMIN', storeId: null, active: true }
const STORES = [
  { id: 1, name: 'Aveiro' },
  { id: 2, name: 'Ílhavo' },
]

/** The POST requests sent to create accounts, with their bodies. */
function creations() {
  return fetch.mock.calls
    .filter(([url, request]) => url === '/api/v1/users' && request?.method === 'POST')
    .map(([, request]) => JSON.parse(request.body))
}

async function openForm(createResponse = json(500, {}), storesResponse = json(200, STORES)) {
  stubApi({
    '/api/v1/users': (request) => {
      if (request?.method !== 'POST') {
        return json(200, [SOFIA])
      }
      return typeof createResponse === 'function' ? createResponse() : createResponse
    },
    '/api/v1/stores': storesResponse,
  })
  loggedInAs('ADMIN')
  renderAt('/accounts')
  await screen.findByRole('row', { name: /sofia@example.test/ })
  return screen.getByRole('form', { name: 'Create account' })
}

function fill(form, { email = 'rita@example.test', name = 'Rita Silva', role, store, password = 'Secret-123' } = {}) {
  const field = (label) => within(form).getByLabelText(label)
  fireEvent.change(field('Email'), { target: { value: email } })
  fireEvent.change(field('Name'), { target: { value: name } })
  if (role) {
    fireEvent.change(field('Role'), { target: { value: role } })
  }
  if (store) {
    fireEvent.change(field('Store'), { target: { value: store } })
  }
  fireEvent.change(field('Initial password'), { target: { value: password } })
}

function submit(form) {
  fireEvent.click(within(form).getByRole('button', { name: 'Create account' }))
}

describe('Create account form (HE-267)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when the admin opens the accounts page, the form asks for each field, labelled and required', async () => {
    const form = await openForm()

    for (const label of ['Email', 'Name', 'Role', 'Store', 'Initial password']) {
      expect(within(form).getByLabelText(label)).toBeRequired()
    }
    expect(within(form).getByLabelText('Email')).toHaveAttribute('type', 'email')
    expect(within(form).getByLabelText('Initial password')).toHaveAttribute('type', 'password')
  })

  it('when the store field is opened, it lists the stores of the platform', async () => {
    const form = await openForm()

    expect(await within(form).findByRole('option', { name: 'Aveiro' })).toHaveValue('1')
    expect(within(form).getByRole('option', { name: 'Ílhavo' })).toHaveValue('2')
  })

  it.each(['OPERATOR', 'CHAIN_MANAGER', 'ADMIN'])('when the role is %s, there is no store field', async (role) => {
    const form = await openForm()

    fireEvent.change(within(form).getByLabelText('Role'), { target: { value: role } })

    expect(within(form).queryByLabelText('Store')).not.toBeInTheDocument()
  })

  it('when the role is technician, the store field is shown', async () => {
    const form = await openForm()

    fireEvent.change(within(form).getByLabelText('Role'), { target: { value: 'TECHNICIAN' } })

    expect(within(form).getByLabelText('Store')).toBeInTheDocument()
  })

  it('when a courier is created, it is sent with its store, appears in the list and the form is cleared', async () => {
    const rita = { id: 7, email: 'rita@example.test', name: 'Rita Silva', role: 'COURIER', storeId: 2, active: true }
    const form = await openForm(json(201, rita))
    await within(form).findByRole('option', { name: 'Ílhavo' })

    fill(form, { store: '2' })
    submit(form)

    expect(await screen.findByRole('row', { name: /rita@example.test/ })).toBeInTheDocument()
    expect(creations()).toEqual([
      {
        email: 'rita@example.test',
        name: 'Rita Silva',
        role: 'COURIER',
        storeId: 2,
        password: 'Secret-123',
      },
    ])
    expect(within(form).getByLabelText('Email')).toHaveValue('')
    expect(within(form).getByLabelText('Initial password')).toHaveValue('')
  })

  it('when an operator is created, it is sent without a store', async () => {
    const op = { id: 9, email: 'op@example.test', name: 'Op', role: 'OPERATOR', storeId: null, active: true }
    const form = await openForm(json(201, op))

    fill(form, { email: 'op@example.test', name: 'Op', role: 'OPERATOR' })
    submit(form)

    expect(await screen.findByRole('row', { name: /op@example.test/ })).toBeInTheDocument()
    expect(creations()[0].storeId).toBeNull()
    expect(creations()[0].role).toBe('OPERATOR')
  })

  it.each([
    [409, 'An account with the email rita@example.test already exists'],
    [400, 'The password must have at least 8 characters and must not be the email.'],
    [404, 'Store 2 not found'],
    [503, 'Accounts cannot be created right now. Try again in a few seconds.'],
  ])('when the API refuses the account (%s), shows its message and keeps what was typed', async (status, detail) => {
    const form = await openForm(json(status, { status, detail }))
    await within(form).findByRole('option', { name: 'Ílhavo' })

    fill(form, { store: '2' })
    submit(form)

    expect(await within(form).findByRole('alert')).toHaveTextContent(detail)
    expect(within(form).getByLabelText('Email')).toHaveValue('rita@example.test')
    expect(within(form).getByLabelText('Initial password')).toHaveValue('Secret-123')
    expect(screen.queryByRole('row', { name: /rita@example.test/ })).not.toBeInTheDocument()
  })

  it('when the backend cannot be reached, says that the account could not be created', async () => {
    const form = await openForm(() => Promise.reject(new TypeError('Failed to fetch')))
    await within(form).findByRole('option', { name: 'Aveiro' })

    fill(form, { store: '1' })
    submit(form)

    expect(await within(form).findByRole('alert')).toHaveTextContent('The account could not be created. Try again.')
  })

  it('when the stores cannot be loaded, says so in the form', async () => {
    const form = await openForm(json(500, {}), json(500, { status: 500 }))

    expect(await within(form).findByRole('alert')).toHaveTextContent('The stores could not be loaded.')
  })
})
