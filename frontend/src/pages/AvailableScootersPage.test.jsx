import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-31 for a delivery 1.5 km away; the store is the courier's own, so none is sent. */
const AVAILABLE_FOR_1_5_KM = '/api/v1/scooters?available=true&deliveryDistanceKm=1.5'

const SC001 = { code: 'SC-001', type: 'STANDARD', batteryPercent: 80 }
const SC002 = { code: 'SC-002', type: 'LONG_RANGE', batteryPercent: 55 }

async function openPage(responses = {}) {
  stubApi(responses)
  loggedInAs('COURIER')
  renderAt('/available-scooters')
  await screen.findByRole('heading', { name: 'Available scooters' })
}

/** The courier types the distance of the delivery and searches. */
function searchFor(distance) {
  fireEvent.change(screen.getByLabelText('Delivery distance (km)'), { target: { value: distance } })
  fireEvent.click(screen.getByRole('button', { name: 'Search' }))
}

function codesShown() {
  return within(screen.getByRole('list', { name: 'Available scooters' }))
    .getAllByRole('listitem')
    .map((item) => within(item).getByTestId('scooter-code').textContent)
}

describe('AvailableScootersPage (HE-183, frontend of HE-31)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when the courier searches for a delivery, lists each scooter with its code, type and battery', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]) })

    searchFor('1.5')

    const list = await screen.findByRole('list', { name: 'Available scooters' })
    const [first, second] = within(list).getAllByRole('listitem')
    expect(within(first).getByText('SC-001')).toBeInTheDocument()
    expect(within(first).getByText('Standard')).toBeInTheDocument()
    expect(within(first).getByText('80%')).toBeInTheDocument()
    expect(within(second).getByText('SC-002')).toBeInTheDocument()
    expect(within(second).getByText('Long range')).toBeInTheDocument()
    expect(within(second).getByText('55%')).toBeInTheDocument()
  })

  it('calls the API of HE-31 with the distance and the token of the courier, and no store', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, []) })

    searchFor('1.5')

    await screen.findByText('No scooter is available for this delivery.')
    const [, request] = fetch.mock.calls.find(([url]) => url === AVAILABLE_FOR_1_5_KM)
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
  })

  it('before the courier searches, does not call the API', async () => {
    await openPage()

    expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
    expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
  })

  it('when the courier filters by type, shows only the scooters of that type', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]) })
    searchFor('1.5')
    await screen.findByRole('list', { name: 'Available scooters' })

    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'LONG_RANGE' } })
    expect(codesShown()).toEqual(['SC-002'])

    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'STANDARD' } })
    expect(codesShown()).toEqual(['SC-001'])

    fireEvent.change(screen.getByLabelText('Type'), { target: { value: '' } })
    expect(codesShown()).toEqual(['SC-001', 'SC-002'])
  })

  it('when no scooter is available, says so', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, []) })

    searchFor('1.5')

    expect(await screen.findByText('No scooter is available for this delivery.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
  })

  it('when no scooter of the chosen type is available, says so', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001]) })
    searchFor('1.5')
    await screen.findByRole('list', { name: 'Available scooters' })

    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'LONG_RANGE' } })

    expect(screen.getByText('No scooter of this type is available for this delivery.')).toBeInTheDocument()
  })

  it.each(['0', '-1', ''])(
    'when the distance is "%s", asks for a distance above 0 and does not call the API',
    async (distance) => {
      await openPage()

      searchFor(distance)

      expect(screen.getByRole('alert')).toHaveTextContent('Enter a delivery distance greater than 0 km.')
      expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
    },
  )

  it('when the scooters cannot be loaded, says so', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(500, { status: 500 }) })

    searchFor('1.5')

    expect(await screen.findByRole('alert')).toHaveTextContent('The scooters could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(401, { status: 401 }) })

    searchFor('1.5')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it('when another role opens the page, shows the forbidden page and does not call the API', () => {
    stubApi()
    loggedInAs('OPERATOR')
    renderAt('/available-scooters')

    expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
  })
})
