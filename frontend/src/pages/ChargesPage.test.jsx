import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The charges to the hypermarket chain (HE-205, with the overtime charges of HE-204): the chain manager and
// the admin see each charge, what it is for, its amount and whether Stripe paid it. They come from
// GET /api/v1/charges, the most recent first; nothing is ever charged to a courier.

const CHARGES = '/api/v1/charges'

const DAMAGE = {
  id: 12,
  bookingId: null,
  maintenanceTicketId: 3,
  type: 'DAMAGE',
  amount: 600,
  currency: 'EUR',
  status: 'PAID',
  chargedTo: 'CHAIN',
  scooterCode: 'AV-03',
  storeName: 'Aveiro',
  createdAt: '2026-12-13T15:05:00Z',
}

const OVERTIME = {
  id: 11,
  bookingId: 7,
  maintenanceTicketId: null,
  type: 'OVERTIME',
  amount: 2.5,
  currency: 'EUR',
  status: 'FAILED',
  chargedTo: 'CHAIN',
  scooterCode: 'IL-01',
  storeName: 'Ílhavo',
  createdAt: '2026-07-01T09:30:00Z',
}

/** A user of this role opens the page; GET /api/v1/charges answers with the given response. */
function openAs(role, response = json(200, [DAMAGE, OVERTIME])) {
  stubApi({ [CHARGES]: response })
  loggedInAs(role)
  renderAt('/charges')
}

describe('Charges page', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it.each(['COURIER', 'OPERATOR', 'TECHNICIAN'])(
      'when a user with role %s opens it, shows the forbidden page',
      (role) => {
        stubApi()
        loggedInAs(role)
        renderAt('/charges')

        expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      },
    )

    it.each(['CHAIN_MANAGER', 'ADMIN'])(
      'when a user with role %s opens it, reads the charges with the token',
      async (role) => {
        openAs(role)

        expect(await screen.findByTestId('charge-12')).toBeInTheDocument()
        const [, request] = fetch.mock.calls.find(([url]) => url === CHARGES)
        expect(request.headers.get('Authorization')).toBe(`Bearer token-of-${role}`)
      },
    )
  })

  it('shows the scooter and the store of each charge, whether it is for a use or a ticket (HE-206)', async () => {
    openAs('CHAIN_MANAGER')

    const damage = within(await screen.findByTestId('charge-12'))
    expect(screen.getByRole('columnheader', { name: 'Scooter' })).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'Store' })).toBeInTheDocument()
    expect(damage.getByText('AV-03')).toBeInTheDocument()
    expect(damage.getByText('Aveiro')).toBeInTheDocument()
    const overtime = within(screen.getByTestId('charge-11'))
    expect(overtime.getByText('IL-01')).toBeInTheDocument()
    expect(overtime.getByText('Ílhavo')).toBeInTheDocument()
  })

  it('when a scooter was damaged or missing, shows the damage charge with its ticket, its amount and that it was paid (BR11)', async () => {
    openAs('CHAIN_MANAGER')

    const row = within(await screen.findByTestId('charge-12'))
    expect(row.getByText('Damage')).toBeInTheDocument()
    expect(row.getByText('Ticket 3')).toBeInTheDocument()
    expect(row.getByText('€600.00')).toBeInTheDocument()
    expect(row.getByText('Paid')).toBeInTheDocument()
    expect(row.getByText('13 Dec 2026, 15:05')).toBeInTheDocument()
  })

  it('when a use ended late, shows the overtime charge with its use, in Lisbon time, and that Stripe refused it (BR7)', async () => {
    openAs('CHAIN_MANAGER')

    const row = within(await screen.findByTestId('charge-11'))
    expect(row.getByText('Overtime')).toBeInTheDocument()
    expect(row.getByText('Use 7')).toBeInTheDocument()
    expect(row.getByText('€2.50')).toBeInTheDocument()
    expect(row.getByText('Failed')).toBeInTheDocument()
    // 09:30 UTC is 10:30 in Lisbon in summer time.
    expect(row.getByText('1 Jul 2026, 10:30')).toBeInTheDocument()
  })

  it('when the charges are listed, keeps the order of the backend, the most recent first', async () => {
    openAs('CHAIN_MANAGER')

    await screen.findByTestId('charge-12')
    const rows = screen.getAllByTestId(/^charge-\d+$/).map((row) => row.dataset.testid)
    expect(rows).toEqual(['charge-12', 'charge-11'])
  })

  it('when the charges are listed, says they are billed to the chain and never to a courier', async () => {
    openAs('CHAIN_MANAGER')

    expect(
      await screen.findByText('Every charge is billed to the hypermarket chain, never to a courier.'),
    ).toBeInTheDocument()
  })

  it('when there are charges, sums what was paid, and counts what Stripe did not pay', async () => {
    openAs(
      'CHAIN_MANAGER',
      json(200, [
        DAMAGE,
        { ...DAMAGE, id: 13, maintenanceTicketId: 4, amount: 900 },
        OVERTIME,
        { ...OVERTIME, id: 14, status: 'PENDING' },
      ]),
    )

    const summary = await screen.findByTestId('charges-summary')
    expect(summary).toHaveTextContent('Paid: €1500.00')
    expect(summary).toHaveTextContent('Failed: 1')
    expect(summary).toHaveTextContent('Pending: 1')
  })

  it('when there are no charges, says so and shows no table', async () => {
    openAs('CHAIN_MANAGER', json(200, []))

    expect(await screen.findByText('There are no charges to the chain.')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('when the backend answers with an error, shows its message', async () => {
    openAs('CHAIN_MANAGER', json(500, { detail: 'The charges are not available right now.' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The charges are not available right now.')
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('when the backend cannot be reached, shows a general message', async () => {
    openAs('CHAIN_MANAGER', () => {
      throw new Error('network down')
    })

    expect(await screen.findByRole('alert')).toHaveTextContent('The charges could not be read. Try again.')
  })
})
