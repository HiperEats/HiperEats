import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-204 and HE-206: the charges to the chain, the most recent first. */
const CHARGES = '/api/v1/charges'

// Winter: Lisbon is UTC+0, so 21:00 UTC is 21:00 in Lisbon.
const PAID = {
  id: 2,
  bookingId: 7,
  type: 'OVERTIME',
  amount: 4,
  currency: 'EUR',
  status: 'PAID',
  chargedTo: 'CHAIN',
  scooterCode: 'AV-02',
  storeName: 'Aveiro',
  createdAt: '2026-12-10T21:00:00Z',
}

const FAILED = {
  ...PAID,
  id: 1,
  bookingId: 5,
  amount: 2,
  status: 'FAILED',
  scooterCode: 'IL-01',
  storeName: 'Ílhavo',
  createdAt: '2026-12-09T20:15:00Z',
}

const PENDING = {
  ...PAID,
  id: 3,
  amount: 2,
  status: 'PENDING',
  scooterCode: 'AV-05',
  createdAt: '2026-12-11T10:00:00Z',
}

async function openPage(response, role = 'CHAIN_MANAGER') {
  stubApi({ [CHARGES]: response })
  loggedInAs(role)
  renderAt('/charges')
  await screen.findByRole('heading', { name: 'Charges to the chain' })
}

async function listedCharges() {
  return within(await screen.findByRole('list', { name: 'Charges to the chain' })).getAllByRole('listitem')
}

describe('ChargesPage (HE-206)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it.each(['CHAIN_MANAGER', 'ADMIN'])(
    'when %s opens it, lists the charges in the order of the API, the most recent first',
    async (role) => {
      await openPage(json(200, [PAID, FAILED, PENDING]), role)

      const codes = (await listedCharges()).map((item) => within(item).getByTestId('charge-scooter').textContent)
      expect(codes).toEqual(['AV-02', 'IL-01', 'AV-05'])
    },
  )

  it('shows the type, the amount in euros, the status, the scooter, the store and the date of each charge', async () => {
    await openPage(json(200, [PAID]))

    const [item] = await listedCharges()
    expect(within(item).getByTestId('charge-type')).toHaveTextContent('Overtime')
    expect(within(item).getByTestId('charge-amount')).toHaveTextContent('€4.00')
    expect(within(item).getByTestId('charge-status')).toHaveTextContent('Paid')
    expect(within(item).getByTestId('charge-scooter')).toHaveTextContent('AV-02')
    expect(within(item).getByTestId('charge-store')).toHaveTextContent('Aveiro')
    expect(within(item).getByTestId('charge-date')).toHaveTextContent('10 Dec 2026, 21:00')
  })

  it('names the status of each charge in words: pending, paid or failed', async () => {
    await openPage(json(200, [PENDING, PAID, FAILED]))

    const [pending, paid, failed] = await listedCharges()
    expect(within(pending).getByTestId('charge-status')).toHaveTextContent('Pending')
    expect(within(paid).getByTestId('charge-status')).toHaveTextContent('Paid')
    expect(within(failed).getByTestId('charge-status')).toHaveTextContent('Failed')
  })

  it('shows the date in Lisbon time in summer too (UTC+1)', async () => {
    await openPage(json(200, [{ ...PAID, createdAt: '2026-07-10T20:00:00Z' }]))

    const [item] = await listedCharges()
    expect(within(item).getByTestId('charge-date')).toHaveTextContent('10 Jul 2026, 21:00')
  })

  it('when there are no charges, says so', async () => {
    await openPage(json(200, []))

    expect(screen.getByText('There are no charges to the chain yet.')).toBeInTheDocument()
  })

  it('when the charges cannot be loaded, says so', async () => {
    stubApi({ [CHARGES]: json(500, { title: 'Internal Server Error', status: 500 }) })
    loggedInAs('CHAIN_MANAGER')
    renderAt('/charges')

    expect(await screen.findByTestId('charges-error')).toHaveTextContent('The charges could not be loaded. Try again.')
  })
})
