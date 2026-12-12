import { act, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where the operator finds a scooter by its code and changes its state: activates and
// deactivates it (HE-180, API of HE-30), retires it (HE-181, API of HE-37) and sends it to
// maintenance (HE-200).

const SCOOTER = '/api/v1/scooters/SC-001'
const STORES = '/api/v1/stores'

function scooter(state) {
  return { code: 'SC-001', type: 'STANDARD', state, storeId: 1 }
}

function find(code = 'SC-001') {
  fireEvent.change(screen.getByLabelText('Scooter code'), { target: { value: code } })
  fireEvent.click(screen.getByRole('button', { name: 'Find' }))
}

function patches() {
  return fetch.mock.calls.filter(([url, request]) => url === SCOOTER && request?.method === 'PATCH')
}

/** Answers GET with the scooter in this state, and PATCH with what `patch` returns. */
function scooterApi(state, patch = () => json(500, null)) {
  return { [SCOOTER]: (request) => (request?.method === 'PATCH' ? patch(request) : json(200, scooter(state))) }
}

function openAsOperator(responses = {}) {
  stubApi({
    [STORES]: json(200, [
      { id: 1, name: 'Aveiro' },
      { id: 2, name: 'Porto' },
    ]),
    ...responses,
  })
  loggedInAs('OPERATOR')
  renderAt('/scooters')
}

async function findScooter(state, patch) {
  openAsOperator(scooterApi(state, patch))
  find()
  return screen.findByTestId('scooter')
}

describe('Scooters page', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it.each(['ADMIN', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER'])(
      'when a user with role %s opens it, shows the forbidden page and no state buttons',
      (role) => {
        stubApi()
        loggedInAs(role)
        renderAt('/scooters')

        expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
        expect(screen.queryByRole('button', { name: 'Activate' })).not.toBeInTheDocument()
        expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
      },
    )
  })

  describe('finding a scooter', () => {
    it('when the code is known, shows its type, store and state, read with the token', async () => {
      const found = await findScooter('AVAILABLE')

      const [, request] = fetch.mock.calls.find(([url]) => url === SCOOTER)
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
      expect(within(found).getByTestId('scooter-code')).toHaveTextContent('SC-001')
      expect(within(found).getByTestId('scooter-type')).toHaveTextContent('Standard')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Available')
      await vi.waitFor(() => expect(within(found).getByTestId('scooter-store')).toHaveTextContent('Aveiro'))
    })

    it('when the stores cannot be read, shows the store of the scooter by its id', async () => {
      openAsOperator({ [STORES]: json(500, null), ...scooterApi('AVAILABLE') })

      find()

      const found = await screen.findByTestId('scooter')
      expect(within(found).getByTestId('scooter-store')).toHaveTextContent(/^1$/)
    })

    it('when the code is unknown, says "Scooter not found"', async () => {
      openAsOperator({ '/api/v1/scooters/NOPE': json(404, { status: 404, detail: 'Scooter NOPE does not exist' }) })

      find('NOPE')

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter not found')
      expect(screen.queryByTestId('scooter')).not.toBeInTheDocument()
    })

    it('when the code is empty, asks for it and calls nothing', () => {
      openAsOperator()

      find('  ')

      expect(screen.getByLabelText('Scooter code')).toHaveAccessibleDescription('Enter the code of the scooter.')
      expect(fetch.mock.calls.filter(([url]) => url.startsWith('/api/v1/scooters'))).toHaveLength(0)
    })

    it('when the code has characters a URL reserves, sends it encoded', async () => {
      openAsOperator({ '/api/v1/scooters/A%2FB': json(404, { status: 404 }) })

      find('A/B')

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter not found')
    })

    it('when the scooter cannot be read, says so', async () => {
      openAsOperator({ [SCOOTER]: () => Promise.reject(new TypeError('Failed to fetch')) })

      find()

      expect(await screen.findByRole('alert')).toHaveTextContent('The scooter could not be read. Try again.')
    })
  })

  describe('activating and deactivating', () => {
    it.each([
      { state: 'INACTIVE', activate: true, deactivate: false },
      { state: 'AVAILABLE', activate: false, deactivate: true },
      { state: 'MAINTENANCE', activate: false, deactivate: true },
      { state: 'RESERVED', activate: false, deactivate: false },
      { state: 'IN_USE', activate: false, deactivate: false },
    ])(
      'when the scooter is $state, Activate enabled: $activate, Deactivate enabled: $deactivate',
      async ({ state, activate, deactivate }) => {
        const found = await findScooter(state)

        expect(within(found).getByRole('button', { name: 'Activate' }).disabled).toBe(!activate)
        expect(within(found).getByRole('button', { name: 'Deactivate' }).disabled).toBe(!deactivate)
      },
    )

    it('when an inactive scooter is activated, sends AVAILABLE and shows the state Available', async () => {
      const found = await findScooter('INACTIVE', () => json(200, scooter('AVAILABLE')))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Available'))
      const [, request] = patches()[0]
      expect(JSON.parse(request.body)).toEqual({ state: 'AVAILABLE' })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
    })

    it.each(['AVAILABLE', 'MAINTENANCE'])(
      'when a scooter %s is deactivated, sends INACTIVE and shows the state Inactive',
      async (state) => {
        const found = await findScooter(state, () => json(200, scooter('INACTIVE')))

        fireEvent.click(within(found).getByRole('button', { name: 'Deactivate' }))

        await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive'))
        expect(JSON.parse(patches()[0][1].body)).toEqual({ state: 'INACTIVE' })
      },
    )

    it('when the API refuses the change (409), shows its message and reads the state again', async () => {
      let reads = 0
      openAsOperator({
        [SCOOTER]: (request) => {
          if (request?.method === 'PATCH') {
            return json(409, { status: 409, detail: 'Scooter SC-001 cannot go from IN_USE to INACTIVE' })
          }
          reads += 1
          return json(200, scooter(reads === 1 ? 'AVAILABLE' : 'IN_USE'))
        },
      })
      find()
      const found = await screen.findByTestId('scooter')

      fireEvent.click(within(found).getByRole('button', { name: 'Deactivate' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter SC-001 cannot go from IN_USE to INACTIVE')
      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('In use'))
      expect(within(found).getByRole('button', { name: 'Deactivate' })).toBeDisabled()
    })

    it('when the change fails with no message, says the state was not changed', async () => {
      const found = await findScooter('INACTIVE', () => json(500, null))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The state could not be changed. Try again.')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })

    it('when the scooter no longer exists (404), says "Scooter not found"', async () => {
      const found = await findScooter('INACTIVE', () =>
        json(404, { status: 404, detail: 'Scooter SC-001 does not exist' }),
      )

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter not found')
      expect(screen.queryByTestId('scooter')).not.toBeInTheDocument()
    })

    it('when the backend cannot be reached, says the state was not changed', async () => {
      const found = await findScooter('AVAILABLE', () => Promise.reject(new TypeError('Failed to fetch')))

      fireEvent.click(within(found).getByRole('button', { name: 'Deactivate' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The state could not be changed. Try again.')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Available')
    })

    it('when a button is clicked twice while changing, changes the state only once', async () => {
      let answer
      const found = await findScooter(
        'INACTIVE',
        () =>
          new Promise((resolve) => {
            answer = resolve
          }),
      )

      const button = within(found).getByRole('button', { name: 'Activate' })
      fireEvent.click(button)
      expect(button).toBeDisabled()
      fireEvent.click(button)
      await act(async () => answer(json(200, scooter('AVAILABLE'))))

      expect(patches()).toHaveLength(1)
    })

    it('when the scooter is retired, shows no state buttons', async () => {
      const found = await findScooter('RETIRED')

      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Retired')
      expect(within(found).queryByRole('button')).not.toBeInTheDocument()
    })

    it('when the API answers 401, goes back to the log-in page', async () => {
      const found = await findScooter('INACTIVE', () => json(401, { status: 401 }))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
      expect(loadSession()).toBeNull()
    })

    it('when the API refuses the role (403), shows its message and the state stays the same', async () => {
      const found = await findScooter('INACTIVE', () => json(403, { status: 403, detail: 'Your role cannot do this.' }))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Your role cannot do this.')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })

    it('when the API refuses the change (409) and the scooter cannot be read again, says its state is unknown', async () => {
      let reads = 0
      openAsOperator({
        [SCOOTER]: (request) => {
          if (request?.method === 'PATCH') {
            return json(409, { status: 409, detail: 'Scooter SC-001 cannot go from IN_USE to INACTIVE' })
          }
          reads += 1
          return reads === 1 ? json(200, scooter('AVAILABLE')) : Promise.reject(new TypeError('Failed to fetch'))
        },
      })
      find()
      const found = await screen.findByTestId('scooter')

      fireEvent.click(within(found).getByRole('button', { name: 'Deactivate' }))

      const alert = await screen.findByRole('alert')
      await vi.waitFor(() =>
        expect(alert).toHaveTextContent('The current state could not be read. Find the scooter again.'),
      )
      expect(alert).toHaveTextContent('Scooter SC-001 cannot go from IN_USE to INACTIVE')
    })
  })

  describe('saying why a button is disabled', () => {
    const CANNOT_ACTIVATE = 'Only an inactive scooter can be activated.'
    const CANNOT_DEACTIVATE = 'Only an available scooter or one in maintenance can be deactivated.'

    it.each([
      { state: 'AVAILABLE', button: 'Activate', hint: CANNOT_ACTIVATE },
      { state: 'MAINTENANCE', button: 'Activate', hint: CANNOT_ACTIVATE },
      { state: 'RESERVED', button: 'Activate', hint: CANNOT_ACTIVATE },
      { state: 'IN_USE', button: 'Activate', hint: CANNOT_ACTIVATE },
      { state: 'INACTIVE', button: 'Deactivate', hint: CANNOT_DEACTIVATE },
      { state: 'RESERVED', button: 'Deactivate', hint: CANNOT_DEACTIVATE },
      { state: 'IN_USE', button: 'Deactivate', hint: CANNOT_DEACTIVATE },
    ])('when the scooter is $state, $button is disabled and says why', async ({ state, button, hint }) => {
      const found = await findScooter(state)

      const disabled = within(found).getByRole('button', { name: button })
      expect(disabled).toBeDisabled()
      expect(disabled).toHaveAccessibleDescription(hint)
    })

    it.each([
      { state: 'INACTIVE', button: 'Activate' },
      { state: 'AVAILABLE', button: 'Deactivate' },
    ])('when $button is enabled for a scooter $state, it has no hint', async ({ state, button }) => {
      const found = await findScooter(state)

      expect(within(found).getByRole('button', { name: button })).toHaveAccessibleDescription('')
    })
  })

  describe('after a change', () => {
    it('when the state changes, says so and moves the focus to that message', async () => {
      const found = await findScooter('INACTIVE', () => json(200, scooter('AVAILABLE')))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      const notice = await within(found).findByRole('status')
      expect(notice).toHaveTextContent('Scooter SC-001 is now Available.')
      await vi.waitFor(() => expect(notice).toHaveFocus())
    })

    it('when the change fails, moves the focus to the error message', async () => {
      const found = await findScooter('INACTIVE', () => json(500, null))

      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))

      const alert = await screen.findByRole('alert')
      await vi.waitFor(() => expect(alert).toHaveFocus())
    })

    it('when another scooter is looked up, the message of the last change is gone', async () => {
      const found = await findScooter('INACTIVE', () => json(200, scooter('AVAILABLE')))
      fireEvent.click(within(found).getByRole('button', { name: 'Activate' }))
      await within(found).findByRole('status')

      find()

      await vi.waitFor(() => expect(screen.queryByRole('status')).not.toBeInTheDocument())
    })
  })

  describe('retiring (HE-181)', () => {
    it.each(['AVAILABLE', 'RESERVED', 'IN_USE', 'MAINTENANCE'])(
      'when the scooter is %s, Retire is disabled and says why',
      async (state) => {
        const found = await findScooter(state)

        const retire = within(found).getByRole('button', { name: 'Retire' })
        expect(retire).toBeDisabled()
        expect(retire).toHaveAccessibleDescription('Only an inactive scooter can be retired.')
      },
    )

    it('when the scooter is inactive, Retire is enabled', async () => {
      const found = await findScooter('INACTIVE')

      expect(within(found).getByRole('button', { name: 'Retire' })).toBeEnabled()
    })

    it('when Retire is clicked, asks for confirmation naming the scooter and calls nothing yet', async () => {
      const found = await findScooter('INACTIVE')

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))

      const confirmation = screen.getByRole('alertdialog', { name: 'Retire scooter SC-001?' })
      expect(confirmation).toHaveTextContent('This cannot be undone')
      expect(patches()).toHaveLength(0)
    })

    it('when the confirmation is cancelled, calls nothing and the scooter stays inactive', async () => {
      const found = await findScooter('INACTIVE')

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
      expect(patches()).toHaveLength(0)
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })

    it('when the confirmation opens, Cancel has the focus', async () => {
      const found = await findScooter('INACTIVE')

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))

      expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus()
    })

    it('when Escape is pressed in the confirmation, closes it and calls nothing', async () => {
      const found = await findScooter('INACTIVE')

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.keyDown(screen.getByRole('button', { name: 'Cancel' }), { key: 'Escape' })

      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
      expect(patches()).toHaveLength(0)
    })

    it('when retiring is confirmed, sends RETIRED, shows the state Retired and no state buttons', async () => {
      const found = await findScooter('INACTIVE', () => json(200, scooter('RETIRED')))

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Retired'))
      expect(JSON.parse(patches()[0][1].body)).toEqual({ state: 'RETIRED' })
      expect(within(found).queryByRole('button')).not.toBeInTheDocument()
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    })

    it('when the API refuses retiring (409), shows its message and reads the state again', async () => {
      let reads = 0
      openAsOperator({
        [SCOOTER]: (request) => {
          if (request?.method === 'PATCH') {
            return json(409, { status: 409, detail: 'Scooter SC-001 cannot go from AVAILABLE to RETIRED' })
          }
          reads += 1
          return json(200, scooter(reads === 1 ? 'INACTIVE' : 'AVAILABLE'))
        },
      })
      find()
      const found = await screen.findByTestId('scooter')

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter SC-001 cannot go from AVAILABLE to RETIRED')
      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Available'))
    })

    it('when the scooter no longer exists (404), says "Scooter not found"', async () => {
      const found = await findScooter('INACTIVE', () =>
        json(404, { status: 404, detail: 'Scooter SC-001 does not exist' }),
      )

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Scooter not found')
    })

    it('when the API answers 401, goes back to the log-in page', async () => {
      const found = await findScooter('INACTIVE', () => json(401, { status: 401 }))

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
      expect(loadSession()).toBeNull()
    })

    it('when the API refuses the role (403), shows its message and the scooter stays inactive', async () => {
      const found = await findScooter('INACTIVE', () => json(403, { status: 403, detail: 'Your role cannot do this.' }))

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Your role cannot do this.')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })

    it('when retiring fails with no message, says the state was not changed', async () => {
      const found = await findScooter('INACTIVE', () => json(500, null))

      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The state could not be changed. Try again.')
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Inactive')
    })
  })

  describe('the retire confirmation (HE-181)', () => {
    async function openConfirmation() {
      const found = await findScooter('INACTIVE', () => json(200, scooter('RETIRED')))
      fireEvent.click(within(found).getByRole('button', { name: 'Retire' }))
      return { found, confirmation: screen.getByRole('alertdialog', { name: 'Retire scooter SC-001?' }) }
    }

    it('when it is open, it is modal', async () => {
      const { confirmation } = await openConfirmation()

      expect(confirmation).toHaveAttribute('aria-modal', 'true')
    })

    it('when Tab is pressed on its last button, the focus goes back to its first one', async () => {
      await openConfirmation()

      fireEvent.keyDown(screen.getByRole('button', { name: 'Cancel' }), { key: 'Tab' })

      expect(screen.getByRole('button', { name: 'Yes, retire SC-001' })).toHaveFocus()
    })

    it('when Shift+Tab is pressed on its first button, the focus goes to its last one', async () => {
      await openConfirmation()
      const confirm = screen.getByRole('button', { name: 'Yes, retire SC-001' })
      confirm.focus()

      fireEvent.keyDown(confirm, { key: 'Tab', shiftKey: true })

      expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus()
    })

    it('when it is open, the state buttons of the page cannot be used', async () => {
      const { found } = await openConfirmation()

      for (const name of ['Activate', 'Deactivate', 'Retire']) {
        expect(within(found).getByRole('button', { name }), name).toBeDisabled()
      }
    })

    it('when it is cancelled, the focus goes back to Retire', async () => {
      const { found } = await openConfirmation()

      fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

      await vi.waitFor(() => expect(within(found).getByRole('button', { name: 'Retire' })).toHaveFocus())
    })

    it('when Escape closes it, the focus goes back to Retire', async () => {
      const { found } = await openConfirmation()

      fireEvent.keyDown(screen.getByRole('button', { name: 'Cancel' }), { key: 'Escape' })

      await vi.waitFor(() => expect(within(found).getByRole('button', { name: 'Retire' })).toHaveFocus())
    })

    it('when retiring is confirmed, says the scooter is now retired and moves the focus to that message', async () => {
      const { found } = await openConfirmation()

      fireEvent.click(screen.getByRole('button', { name: 'Yes, retire SC-001' }))

      const notice = await within(found).findByRole('status')
      expect(notice).toHaveTextContent('Scooter SC-001 is now Retired.')
      await vi.waitFor(() => expect(notice).toHaveFocus())
    })
  })

  describe('sending to maintenance (HE-200)', () => {
    const TICKETS = '/api/v1/maintenance-tickets'
    const FAILED = 'The scooter could not be sent to maintenance. Try again.'

    function ticket(dueAt = '2026-12-10T21:00:00Z') {
      return {
        id: 12,
        scooterCode: 'SC-001',
        reason: 'OPERATOR_REPORT',
        description: 'Brake lever is loose',
        status: 'OPEN',
        openedAt: '2026-12-10T14:30:00Z',
        dueAt,
      }
    }

    function ticketsSent() {
      return fetch.mock.calls.filter(([url]) => url === TICKETS)
    }

    function scooterReads() {
      return fetch.mock.calls.filter(([url]) => url === SCOOTER)
    }

    /** Finds an available scooter and opens the form; POST answers what `send` returns. */
    async function openForm(send = () => json(500, null), responses = scooterApi('AVAILABLE')) {
      openAsOperator({ ...responses, [TICKETS]: send })
      find()
      const found = await screen.findByTestId('scooter')
      fireEvent.click(within(found).getByRole('button', { name: 'Send to maintenance' }))
      return { found, form: screen.getByTestId('maintenance-form'), reason: screen.getByLabelText('Reason') }
    }

    function submit(reason, text) {
      fireEvent.change(reason, { target: { value: text } })
      const send = screen.getByRole('button', { name: 'Send' })
      // A real click moves the focus to the button; fireEvent does not.
      send.focus()
      fireEvent.click(send)
    }

    /** Answers the first read with an available scooter and the next ones with what `again` returns. */
    function readAgain(again) {
      let reads = 0
      return {
        [SCOOTER]: () => {
          reads += 1
          return reads === 1 ? json(200, scooter('AVAILABLE')) : again()
        },
      }
    }

    const refused = () => json(409, { status: 409, detail: 'Scooter SC-001 cannot go from RESERVED to MAINTENANCE' })

    it('when the scooter is available, Send to maintenance is enabled and has no hint', async () => {
      const found = await findScooter('AVAILABLE')

      const send = within(found).getByRole('button', { name: 'Send to maintenance' })
      expect(send).toBeEnabled()
      expect(send).toHaveAccessibleDescription('')
    })

    it.each(['INACTIVE', 'RESERVED', 'IN_USE', 'MAINTENANCE'])(
      'when the scooter is %s, Send to maintenance is disabled and says why',
      async (state) => {
        const found = await findScooter(state)

        const send = within(found).getByRole('button', { name: 'Send to maintenance' })
        expect(send).toBeDisabled()
        expect(send).toHaveAccessibleDescription('Only an available scooter can be sent to maintenance.')
      },
    )

    it('when Send to maintenance is clicked, asks for the reason, with the focus on it, and calls nothing yet', async () => {
      const { form, reason } = await openForm()

      expect(form).toContainElement(reason)
      expect(reason).toHaveValue('')
      expect(reason).toHaveFocus()
      expect(ticketsSent()).toHaveLength(0)
    })

    it('when the form is open, the state buttons of the page cannot be used', async () => {
      const { found } = await openForm()

      for (const name of ['Activate', 'Deactivate', 'Retire', 'Send to maintenance']) {
        expect(within(found).getByRole('button', { name }), name).toBeDisabled()
      }
    })

    it.each([
      { way: 'Cancel', close: () => fireEvent.click(screen.getByRole('button', { name: 'Cancel' })) },
      { way: 'Escape', close: () => fireEvent.keyDown(screen.getByLabelText('Reason'), { key: 'Escape' }) },
    ])('when $way closes the form, calls nothing and the focus goes back to its button', async ({ close }) => {
      const { found, reason } = await openForm()
      fireEvent.change(reason, { target: { value: 'Brake lever is loose' } })

      close()

      expect(screen.queryByTestId('maintenance-form')).not.toBeInTheDocument()
      expect(ticketsSent()).toHaveLength(0)
      await vi.waitFor(() => expect(within(found).getByRole('button', { name: 'Send to maintenance' })).toHaveFocus())
    })

    it('when the form is opened again after a cancel, it has neither the old reason nor its error', async () => {
      const { found, reason } = await openForm()
      submit(reason, 'a'.repeat(501))
      fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

      fireEvent.click(within(found).getByRole('button', { name: 'Send to maintenance' }))

      expect(screen.getByLabelText('Reason')).toHaveValue('')
      expect(screen.queryByTestId('maintenance-reason-error')).not.toBeInTheDocument()
    })

    it.each([
      { problem: 'empty', text: '', error: 'Enter the reason.' },
      { problem: 'blank', text: ' \n ', error: 'Enter the reason.' },
      { problem: 'longer than 500 characters', text: 'a'.repeat(501), error: 'Use at most 500 characters.' },
    ])('when the reason is $problem, says so on the field and calls nothing', async ({ text, error }) => {
      const { reason } = await openForm()

      submit(reason, text)

      expect(screen.getByTestId('maintenance-reason-error')).toHaveTextContent(error)
      expect(reason).toBeInvalid()
      expect(reason).toHaveAccessibleDescription(error)
      await vi.waitFor(() => expect(reason).toHaveFocus())
      expect(ticketsSent()).toHaveLength(0)
    })

    it.each([
      { what: 'a reason with spaces around it', sent: 'Brake lever is loose' },
      { what: 'a reason of exactly 500 characters without the spaces around it', sent: 'a'.repeat(500) },
    ])('when $what is sent, posts it trimmed, with the code of the scooter and the token', async ({ sent }) => {
      const { reason } = await openForm(() => json(201, ticket()))

      submit(reason, `  ${sent}\n`)

      await screen.findByTestId('scooter-notice')
      const [, request] = ticketsSent()[0]
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ scooterCode: 'SC-001', reason: sent })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
    })

    it('when the form is submitted twice while sending, sends it only once', async () => {
      let answer
      const { reason } = await openForm(
        () =>
          new Promise((resolve) => {
            answer = resolve
          }),
      )

      submit(reason, 'Brake lever is loose')
      fireEvent.submit(reason.form)
      await act(async () => answer(json(201, ticket())))

      expect(ticketsSent()).toHaveLength(1)
    })

    it('when the reason is being sent, neither Cancel nor Escape closes the form', async () => {
      const { form, reason } = await openForm(() => new Promise(() => {}))

      submit(reason, 'Brake lever is loose')
      fireEvent.keyDown(reason, { key: 'Escape' })

      expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled()
      expect(form).toBeInTheDocument()
    })

    it('when the ticket is created, closes the form and shows the state Maintenance without reading it again', async () => {
      const { found, reason } = await openForm(() => json(201, ticket()))

      submit(reason, 'Brake lever is loose')

      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Maintenance'))
      expect(screen.queryByTestId('maintenance-form')).not.toBeInTheDocument()
      expect(scooterReads()).toHaveLength(1)
    })

    it.each([
      { season: 'winter (Lisbon is UTC)', dueAt: '2026-12-10T21:00:00Z', shown: '10 Dec, 21:00' },
      { season: 'summer (Lisbon is UTC+1)', dueAt: '2026-07-10T20:00:00Z', shown: '10 Jul, 21:00' },
    ])('when the ticket is due in $season, says its deadline in Lisbon time', async ({ dueAt, shown }) => {
      const { found, reason } = await openForm(() => json(201, ticket(dueAt)))

      submit(reason, 'Brake lever is loose')

      const notice = await within(found).findByRole('status')
      expect(notice).toHaveTextContent(`Scooter SC-001 is now in maintenance. Ticket 12 is due ${shown}.`)
    })

    it('when the ticket is created, moves the focus to the message that says so', async () => {
      const { found, reason } = await openForm(() => json(201, ticket()))

      submit(reason, 'Brake lever is loose')

      const notice = await within(found).findByTestId('scooter-notice')
      await vi.waitFor(() => expect(notice).toHaveFocus())
    })

    it('when the scooter is no longer available (409), closes the form, says why and reads the state again', async () => {
      const { found, reason } = await openForm(
        refused,
        readAgain(() => json(200, scooter('RESERVED'))),
      )

      submit(reason, 'Brake lever is loose')

      const message = await screen.findByTestId('scooter-message')
      expect(message).toHaveTextContent('Scooter SC-001 cannot go from RESERVED to MAINTENANCE')
      await vi.waitFor(() => expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Reserved'))
      expect(screen.queryByTestId('maintenance-form')).not.toBeInTheDocument()
      await vi.waitFor(() => expect(message).toHaveFocus())
    })

    it('when the API refuses it (409) but the scooter is still available, keeps the form open with its reason', async () => {
      const { reason } = await openForm(() =>
        json(409, { status: 409, detail: 'Another change of the same resource is in progress; try again' }),
      )

      submit(reason, 'Brake lever is loose')

      const message = await screen.findByTestId('scooter-message')
      expect(message).toHaveTextContent('Another change of the same resource is in progress; try again')
      await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled())
      expect(screen.getByLabelText('Reason')).toHaveValue('Brake lever is loose')
    })

    it('when the form is cancelled after a failure, the message of the failure goes away', async () => {
      const { reason } = await openForm()
      submit(reason, 'Brake lever is loose')
      await screen.findByTestId('scooter-message')
      await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Cancel' })).toBeEnabled())

      fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(screen.queryByTestId('scooter-message')).not.toBeInTheDocument()
    })

    it('when the API refuses it (409) and the scooter cannot be read again, says its state is unknown', async () => {
      const { reason } = await openForm(
        refused,
        readAgain(() => Promise.reject(new TypeError('Failed to fetch'))),
      )

      submit(reason, 'Brake lever is loose')

      const message = await screen.findByTestId('scooter-message')
      await vi.waitFor(() =>
        expect(message).toHaveTextContent('The current state could not be read. Find the scooter again.'),
      )
      expect(message).toHaveTextContent('Scooter SC-001 cannot go from RESERVED to MAINTENANCE')
    })

    it('when the scooter no longer exists (404), says "Scooter not found"', async () => {
      const { reason } = await openForm(() => json(404, { status: 404, detail: 'Scooter SC-001 does not exist' }))

      submit(reason, 'Brake lever is loose')

      expect(await screen.findByTestId('scooter-message')).toHaveTextContent('Scooter not found')
      expect(screen.queryByTestId('scooter')).not.toBeInTheDocument()
    })

    it.each([
      {
        failure: 'the API refuses the reason (400)',
        send: () => json(400, { status: 400, detail: 'The reason is not valid' }),
        says: 'The reason is not valid',
      },
      { failure: 'the API fails with no message (500)', send: () => json(500, null), says: FAILED },
      {
        failure: 'the backend cannot be reached',
        send: () => Promise.reject(new TypeError('Failed to fetch')),
        says: FAILED,
      },
    ])('when $failure, says so and keeps the form open with its reason', async ({ send, says }) => {
      const { found, reason } = await openForm(send)

      submit(reason, 'Brake lever is loose')

      const message = await screen.findByTestId('scooter-message')
      expect(message).toHaveTextContent(says)
      await vi.waitFor(() => expect(message).toHaveFocus())
      expect(screen.getByLabelText('Reason')).toHaveValue('Brake lever is loose')
      await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled())
      expect(within(found).getByTestId('scooter-state')).toHaveTextContent('Available')
    })

    it('when another scooter is found, closes the form', async () => {
      await openForm(undefined, {
        ...scooterApi('AVAILABLE'),
        '/api/v1/scooters/SC-002': json(200, { ...scooter('AVAILABLE'), code: 'SC-002' }),
      })

      find('SC-002')

      await vi.waitFor(() => expect(screen.getByTestId('scooter-code')).toHaveTextContent('SC-002'))
      expect(screen.queryByTestId('maintenance-form')).not.toBeInTheDocument()
    })
  })
})
