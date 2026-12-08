import { act, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where the operator registers a scooter at a store (HE-179, API of HE-29). The stores
// are listed by GET /api/v1/stores (HE-267).

const SCOOTERS = '/api/v1/scooters'
const STORES = '/api/v1/stores'
const STORE_LIST = [
  { id: 1, name: 'Aveiro' },
  { id: 2, name: 'Porto' },
  { id: 99, name: 'Closed meanwhile' },
]

function fillIn({ code = 'SC-001', type = 'STANDARD', storeId = '1' } = {}) {
  fireEvent.change(screen.getByLabelText('Code'), { target: { value: code } })
  fireEvent.change(screen.getByLabelText('Type'), { target: { value: type } })
  fireEvent.change(screen.getByLabelText('Store'), { target: { value: storeId } })
}

function register() {
  fireEvent.click(screen.getByRole('button', { name: 'Register' }))
}

function postsToScooters() {
  return fetch.mock.calls.filter(([url]) => url === SCOOTERS)
}

/** Opens the page as an operator and waits until the stores are listed. */
async function openAsOperator(responses = {}) {
  stubApi({ [STORES]: json(200, STORE_LIST), ...responses })
  loggedInAs('OPERATOR')
  renderAt('/scooters/new')
  await screen.findByRole('option', { name: 'Aveiro' })
}

describe('Register scooter page', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it('when an operator is logged in, the menu has "Register scooter" and the page opens', async () => {
      await openAsOperator()

      const menu = screen.getByRole('navigation', { name: 'Main' })
      expect(within(menu).getByRole('link', { name: 'Register scooter' })).toHaveAttribute('href', '/scooters/new')
      expect(screen.getByRole('heading', { name: 'Register scooter' })).toBeInTheDocument()
    })

    it.each(['ADMIN', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER'])(
      'when a user with role %s opens it, shows the forbidden page and no menu entry',
      (role) => {
        stubApi()
        loggedInAs(role)
        renderAt('/scooters/new')

        expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
        expect(screen.queryByRole('link', { name: 'Register scooter' })).not.toBeInTheDocument()
        expect(screen.queryByLabelText('Code')).not.toBeInTheDocument()
      },
    )
  })

  describe('the form', () => {
    it('when it opens, asks for the code, the type and the store, all required', async () => {
      await openAsOperator()

      expect(screen.getByLabelText('Code')).toBeRequired()
      expect(screen.getByLabelText('Type')).toBeRequired()
      expect(screen.getByLabelText('Store')).toBeRequired()
    })

    it('when it opens, lists the stores of the platform by name, read with the token', async () => {
      await openAsOperator()

      const options = within(screen.getByLabelText('Store'))
        .getAllByRole('option')
        .filter((option) => option.value !== '')
      expect(options.map((option) => [option.value, option.textContent])).toEqual([
        ['1', 'Aveiro'],
        ['2', 'Porto'],
        ['99', 'Closed meanwhile'],
      ])
      const [, request] = fetch.mock.calls.find(([url]) => url === STORES)
      expect(new Headers(request?.headers).get('Authorization')).toBe('Bearer token-of-OPERATOR')
    })

    it('when the stores cannot be loaded, says so', async () => {
      stubApi({ [STORES]: json(500, null) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')

      expect(await screen.findByRole('alert')).toHaveTextContent('The stores could not be loaded.')
    })

    it('when the stores cannot be loaded and the form is sent, still says the stores could not be loaded', async () => {
      stubApi({ [STORES]: json(500, null) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')
      await screen.findByRole('alert')

      fillIn({ storeId: '' })
      register()

      expect(screen.getByRole('alert')).toHaveTextContent('The stores could not be loaded.')
      expect(screen.getByLabelText('Store')).toHaveAccessibleDescription('Choose the store.')
      expect(postsToScooters()).toHaveLength(0)
    })

    it('when the stores cannot be loaded and the operator tries again, lists them and no longer says so', async () => {
      let storesUp = false
      stubApi({ [STORES]: () => (storesUp ? json(200, STORE_LIST) : json(500, null)) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')
      await screen.findByRole('alert')

      storesUp = true
      fireEvent.click(screen.getByRole('button', { name: 'Try again' }))

      expect(await screen.findByRole('option', { name: 'Aveiro' })).toHaveValue('1')
      expect(screen.queryByRole('alert')).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument()
    })

    it('when the stores still cannot be loaded after trying again, says so again', async () => {
      stubApi({ [STORES]: json(500, null) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')
      await screen.findByRole('alert')
      const callsBefore = fetch.mock.calls.filter(([url]) => url === STORES).length

      fireEvent.click(screen.getByRole('button', { name: 'Try again' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The stores could not be loaded.')
      expect(fetch.mock.calls.filter(([url]) => url === STORES).length).toBeGreaterThan(callsBefore)
    })

    it('when there are no stores, says so', async () => {
      stubApi({ [STORES]: json(200, []) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')

      expect(await screen.findByText('There are no stores to register a scooter at.')).toBeInTheDocument()
    })

    it('when the stores cannot be read because the session ended (401), goes back to the log-in page', async () => {
      stubApi({ [STORES]: json(401, { status: 401 }) })
      loggedInAs('OPERATOR')
      renderAt('/scooters/new')

      expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    })

    it('when it opens, offers the types the API accepts', async () => {
      await openAsOperator()

      const options = within(screen.getByLabelText('Type'))
        .getAllByRole('option')
        .filter((option) => option.value !== '')
      expect(options.map((option) => [option.value, option.textContent])).toEqual([
        ['STANDARD', 'Standard'],
        ['LONG_RANGE', 'Long range'],
      ])
    })

    it('when the required fields are empty, shows an error next to each one and sends nothing', async () => {
      await openAsOperator()

      register()

      expect(screen.getByLabelText('Code')).toHaveAccessibleDescription('Enter the code.')
      expect(screen.getByLabelText('Type')).toHaveAccessibleDescription('Choose the type.')
      expect(screen.getByLabelText('Store')).toHaveAccessibleDescription('Choose the store.')
      expect(screen.getByLabelText('Code')).toBeInvalid()
      expect(postsToScooters()).toHaveLength(0)
    })

    it('when the form is sent with invalid fields, moves the focus to the first one, so its error is read', async () => {
      await openAsOperator()

      register()
      expect(screen.getByLabelText('Code')).toHaveFocus()

      fillIn({ type: '' })
      register()
      expect(screen.getByLabelText('Type')).toHaveFocus()
    })

    it.each([
      { field: 'Code', typed: 'only spaces', values: { code: '   ' }, error: 'Enter the code.' },
      { field: 'Code', typed: 'SC 001', values: { code: 'SC 001' }, error: 'Use 1 to 32 letters, digits or hyphens.' },
      {
        field: 'Code',
        typed: '33 characters',
        values: { code: 'A'.repeat(33) },
        error: 'Use 1 to 32 letters, digits or hyphens.',
      },
      { field: 'Type', typed: 'not chosen', values: { type: '' }, error: 'Choose the type.' },
      { field: 'Store', typed: 'not chosen', values: { storeId: '' }, error: 'Choose the store.' },
    ])('when the $field is $typed, says so and sends nothing', async ({ field, values, error }) => {
      await openAsOperator()

      fillIn(values)
      register()

      expect(screen.getByLabelText(field)).toHaveAccessibleDescription(error)
      expect(postsToScooters()).toHaveLength(0)
    })
  })

  describe('registering', () => {
    it('when the API answers 201, sends the scooter with the token and shows it inactive', async () => {
      await openAsOperator({
        [SCOOTERS]: json(201, { code: 'SC-001', type: 'LONG_RANGE', state: 'INACTIVE', storeId: 2 }),
      })

      fillIn({ code: ' SC-001 ', type: 'LONG_RANGE', storeId: '2' })
      register()

      const registered = await screen.findByTestId('registered-scooter')
      const [, request] = postsToScooters()[0]
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ code: 'SC-001', type: 'LONG_RANGE', storeId: 2 })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
      expect(within(registered).getByTestId('scooter-code')).toHaveTextContent('SC-001')
      expect(within(registered).getByTestId('scooter-type')).toHaveTextContent('Long range')
      expect(within(registered).getByTestId('scooter-store')).toHaveTextContent('Porto')
      expect(within(registered).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })

    it('when the scooter is registered, empties the form for the next one', async () => {
      await openAsOperator({
        [SCOOTERS]: json(201, { code: 'SC-001', type: 'STANDARD', state: 'INACTIVE', storeId: 1 }),
      })

      fillIn()
      register()

      await screen.findByTestId('registered-scooter')
      expect(screen.getByLabelText('Code')).toHaveValue('')
      expect(screen.getByLabelText('Type')).toHaveValue('')
      expect(screen.getByLabelText('Store')).toHaveValue('')
    })

    it('when the next registration is refused, no longer shows the scooter registered before', async () => {
      let attempt = 0
      await openAsOperator({
        [SCOOTERS]: () => {
          attempt += 1
          return attempt === 1
            ? json(201, { code: 'SC-001', type: 'STANDARD', state: 'INACTIVE', storeId: 1 })
            : json(409, { status: 409, detail: 'A scooter with code SC-001 already exists' })
        },
      })

      fillIn()
      register()
      await screen.findByTestId('registered-scooter')
      fillIn()
      register()

      expect(await screen.findByRole('alert')).toHaveTextContent('A scooter with code SC-001 already exists')
      expect(screen.queryByTestId('registered-scooter')).not.toBeInTheDocument()
    })

    it('when the store is at capacity (BR13), shows the refusal naming the rule and keeps what was typed', async () => {
      await openAsOperator({
        [SCOOTERS]: json(422, {
          status: 422,
          title: 'Store at capacity',
          rule: 'BR13',
          detail: 'BR13: store 1 is at its fleet capacity of 10 scooters',
        }),
      })

      fillIn({ code: 'SC-011', type: 'STANDARD', storeId: '1' })
      register()

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'BR13: store 1 is at its fleet capacity of 10 scooters',
      )
      expect(screen.getByLabelText('Code')).toHaveValue('SC-011')
      expect(screen.getByLabelText('Type')).toHaveValue('STANDARD')
      expect(screen.getByLabelText('Store')).toHaveValue('1')
      expect(screen.queryByTestId('registered-scooter')).not.toBeInTheDocument()
    })

    it.each([
      { status: 409, detail: 'A scooter with code SC-001 already exists' },
      { status: 404, detail: 'Store 99 does not exist' },
    ])('when the API answers $status, shows its message and keeps what was typed', async ({ status, detail }) => {
      await openAsOperator({ [SCOOTERS]: json(status, { status, detail }) })

      fillIn({ code: 'SC-001', type: 'LONG_RANGE', storeId: '99' })
      register()

      expect(await screen.findByRole('alert')).toHaveTextContent(detail)
      expect(screen.getByLabelText('Code')).toHaveValue('SC-001')
      expect(screen.getByLabelText('Type')).toHaveValue('LONG_RANGE')
      expect(screen.getByLabelText('Store')).toHaveValue('99')
    })

    it('when the answer has no message, or the backend cannot be reached, says the scooter was not registered', async () => {
      let attempt = 0
      await openAsOperator({
        [SCOOTERS]: () => {
          attempt += 1
          return attempt === 1 ? json(500, null) : Promise.reject(new TypeError('Failed to fetch'))
        },
      })

      fillIn()
      register()
      expect(await screen.findByRole('alert')).toHaveTextContent('The scooter could not be registered. Try again.')

      register()
      await act(async () => {})
      expect(screen.getByRole('alert')).toHaveTextContent('The scooter could not be registered. Try again.')
      expect(postsToScooters()).toHaveLength(2)
    })

    it('when the form is sent twice while registering, registers only once', async () => {
      let answer
      await openAsOperator({
        [SCOOTERS]: () =>
          new Promise((resolve) => {
            answer = resolve
          }),
      })

      fillIn()
      register()
      const button = screen.getByRole('button', { name: 'Register' })
      expect(button).toBeDisabled()
      fireEvent.submit(button.closest('form'))
      await act(async () => answer(json(201, { code: 'SC-001', type: 'STANDARD', state: 'INACTIVE', storeId: 1 })))

      expect(postsToScooters()).toHaveLength(1)
    })

    it('when the API answers 401, goes back to the log-in page', async () => {
      await openAsOperator({ [SCOOTERS]: json(401, { status: 401 }) })

      fillIn()
      register()

      expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
      expect(loadSession()).toBeNull()
    })
  })
})
