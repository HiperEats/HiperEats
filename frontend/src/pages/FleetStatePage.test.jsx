import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-61: the fleet state of every store. */
const FLEET_STATE = '/api/v1/stores/fleet-state'

const AVEIRO = {
  storeId: 1,
  storeName: 'Aveiro',
  scootersByState: { INACTIVE: 1, AVAILABLE: 3, RESERVED: 0, IN_USE: 2, MAINTENANCE: 2 },
  inMaintenance: [
    { code: 'AV-04', type: 'STANDARD', state: 'MAINTENANCE', batteryPercent: null },
    { code: 'AV-05', type: 'STANDARD', state: 'MAINTENANCE', batteryPercent: 40 },
  ],
  lowBattery: [
    { code: 'AV-02', type: 'LONG_RANGE', state: 'AVAILABLE', batteryPercent: 12 },
    { code: 'AV-06', type: 'STANDARD', state: 'IN_USE', batteryPercent: 15 },
  ],
}

const ILHAVO = {
  storeId: 2,
  storeName: 'Ílhavo',
  scootersByState: { INACTIVE: 0, AVAILABLE: 0, RESERVED: 0, IN_USE: 0, MAINTENANCE: 0 },
  inMaintenance: [],
  lowBattery: [],
}

async function openPage(response, role = 'OPERATOR') {
  stubApi({ [FLEET_STATE]: response })
  loggedInAs(role)
  renderAt('/fleet')
  await screen.findByRole('heading', { name: 'Fleet state' })
}

function storeSection(name) {
  return screen.getByRole('region', { name })
}

function countOf(store, state) {
  return within(storeSection(store)).getByTestId(`count-${state}`).textContent
}

describe('FleetStatePage (HE-61)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it.each(['OPERATOR', 'TECHNICIAN'])('when %s opens it, shows one section per store', async (role) => {
    await openPage(json(200, [AVEIRO, ILHAVO]), role)

    expect(await screen.findByRole('region', { name: 'Aveiro' })).toBeInTheDocument()
    expect(storeSection('Ílhavo')).toBeInTheDocument()
  })

  it('shows how many scooters of each store are in each state', async () => {
    await openPage(json(200, [AVEIRO]))
    await screen.findByRole('region', { name: 'Aveiro' })

    expect(countOf('Aveiro', 'AVAILABLE')).toBe('3')
    expect(countOf('Aveiro', 'IN_USE')).toBe('2')
    expect(countOf('Aveiro', 'RESERVED')).toBe('0')
    expect(countOf('Aveiro', 'MAINTENANCE')).toBe('2')
    expect(countOf('Aveiro', 'INACTIVE')).toBe('1')
    expect(within(storeSection('Aveiro')).getByText('Available')).toBeInTheDocument()
    expect(within(storeSection('Aveiro')).getByText('In use')).toBeInTheDocument()
  })

  it('lists the scooters in maintenance of each store', async () => {
    await openPage(json(200, [AVEIRO]))
    await screen.findByRole('region', { name: 'Aveiro' })

    const list = within(storeSection('Aveiro')).getByRole('list', { name: 'In maintenance' })
    expect(
      within(list)
        .getAllByRole('listitem')
        .map((item) => within(item).getByTestId('scooter-code').textContent),
    ).toEqual(['AV-04', 'AV-05'])
  })

  it('shows the battery of the scooters in maintenance, or a dash when it has not reported yet', async () => {
    await openPage(json(200, [AVEIRO]))
    await screen.findByRole('region', { name: 'Aveiro' })

    const [noReading, withReading] = within(
      within(storeSection('Aveiro')).getByRole('list', { name: 'In maintenance' }),
    ).getAllByRole('listitem')
    expect(within(noReading).getByTestId('battery')).toHaveTextContent('—')
    expect(within(withReading).getByTestId('battery')).toHaveTextContent('40%')
  })

  it('shows how many scooters each store has in all', async () => {
    await openPage(
      json(200, [
        AVEIRO,
        ILHAVO,
        { ...ILHAVO, storeId: 3, storeName: 'Porto', scootersByState: { ...ILHAVO.scootersByState, AVAILABLE: 1 } },
      ]),
    )
    await screen.findByRole('region', { name: 'Aveiro' })

    expect(within(storeSection('Aveiro')).getByTestId('store-total')).toHaveTextContent('8 scooters')
    expect(within(storeSection('Porto')).getByTestId('store-total')).toHaveTextContent('1 scooter')
    expect(within(storeSection('Ílhavo')).getByTestId('store-total')).toHaveTextContent('0 scooters')
  })

  it('marks the states with no scooter, so that the others stand out', async () => {
    await openPage(json(200, [AVEIRO]))
    await screen.findByRole('region', { name: 'Aveiro' })

    expect(within(storeSection('Aveiro')).getByTestId('count-RESERVED').parentElement).toHaveClass('fleet-count-zero')
    expect(within(storeSection('Aveiro')).getByTestId('count-AVAILABLE').parentElement).not.toHaveClass(
      'fleet-count-zero',
    )
  })

  it('lists the scooters with low battery with their battery level, in the order of the API (BR8)', async () => {
    await openPage(json(200, [AVEIRO]))
    await screen.findByRole('region', { name: 'Aveiro' })

    const list = within(storeSection('Aveiro')).getByRole('list', { name: 'Low battery' })
    const [first, second] = within(list).getAllByRole('listitem')
    expect(within(first).getByTestId('scooter-code')).toHaveTextContent('AV-02')
    expect(within(first).getByText('12%')).toBeInTheDocument()
    expect(within(second).getByTestId('scooter-code')).toHaveTextContent('AV-06')
    expect(within(second).getByText('15%')).toBeInTheDocument()
  })

  it('when a store has no scooter in maintenance or with low battery, says so', async () => {
    await openPage(json(200, [ILHAVO]))
    await screen.findByRole('region', { name: 'Ílhavo' })

    expect(within(storeSection('Ílhavo')).getByText('No scooter in maintenance.')).toBeInTheDocument()
    expect(within(storeSection('Ílhavo')).getByText('No scooter with low battery.')).toBeInTheDocument()
  })

  it('when there are no stores, says so', async () => {
    await openPage(json(200, []))

    expect(await screen.findByText('There are no stores yet.')).toBeInTheDocument()
  })

  it('when the fleet state cannot be loaded, says so', async () => {
    await openPage(json(500, { status: 500 }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The fleet state could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ [FLEET_STATE]: json(401, { status: 401 }) })
    loggedInAs('OPERATOR')
    renderAt('/fleet')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it.each(['COURIER', 'CHAIN_MANAGER', 'ADMIN'])(
    'when %s opens it, shows the forbidden page and does not call the API',
    (role) => {
      stubApi()
      loggedInAs(role)
      renderAt('/fleet')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(fetch).not.toHaveBeenCalledWith(FLEET_STATE, expect.anything())
    },
  )
})
