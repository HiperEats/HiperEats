import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-39: the courier's uses, the one in progress first, then the past ones, newest first. */
const BOOKINGS = '/api/v1/bookings'

// Winter: Lisbon is UTC+0, so 20:00 UTC is 20:00 in Lisbon. A use of 40 min and 12.5 km with an
// overtime of €2 (BR7, BR10).
const ENDED = {
  id: 2,
  scooterCode: 'AV-02',
  storeName: 'Aveiro',
  startedAt: '2026-12-10T20:00:00Z',
  endedAt: '2026-12-10T20:40:00Z',
  state: 'ENDED',
  durationMinutes: 40,
  distanceKm: 12.5,
  overtimeCharge: 2,
}

const IN_PROGRESS = {
  id: 3,
  scooterCode: 'AV-05',
  storeName: 'Aveiro',
  startedAt: '2026-12-11T10:00:00Z',
  endedAt: null,
  state: 'IN_PROGRESS',
  durationMinutes: 12,
  distanceKm: null,
  overtimeCharge: null,
}

const OLDER = {
  id: 1,
  scooterCode: 'IL-01',
  storeName: 'Ílhavo',
  startedAt: '2026-12-09T19:00:00Z',
  endedAt: '2026-12-09T19:30:00Z',
  state: 'ENDED',
  durationMinutes: 30,
  distanceKm: 3.2,
  overtimeCharge: 0,
}

/** The courier opens the page with this answer of the API. */
async function openMyTrips(answer) {
  stubApi({ [BOOKINGS]: answer })
  loggedInAs('COURIER')
  renderAt('/my-trips')
  await screen.findByRole('heading', { name: 'My trips' })
}

/** The uses of the list, in the order they are shown. */
async function listedTrips() {
  return within(await screen.findByRole('list', { name: 'My trips' })).getAllByRole('listitem')
}

/** The text of one field of a use in the list. */
function field(item, testId) {
  return within(item).getByTestId(testId).textContent
}

describe('MyTripsPage (HE-39)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when the courier has uses, lists them in the order of the API: the one in progress, then the past ones', async () => {
    await openMyTrips(json(200, [IN_PROGRESS, ENDED, OLDER]))

    const codes = (await listedTrips()).map((item) => field(item, 'trip-scooter'))
    expect(codes).toEqual(['AV-05', 'AV-02', 'IL-01'])
  })

  it('when a use has ended, shows its scooter, its store, its duration, its distance and the overtime to the chain', async () => {
    await openMyTrips(json(200, [ENDED]))

    const [item] = await listedTrips()
    expect(field(item, 'trip-scooter')).toBe('AV-02')
    expect(field(item, 'trip-store')).toBe('Aveiro')
    expect(field(item, 'trip-duration')).toBe('40 min')
    expect(field(item, 'trip-distance')).toBe('12.5 km')
    expect(field(item, 'trip-overtime')).toBe('€2.00')
    expect(within(item).queryByText('In progress')).not.toBeInTheDocument()
  })

  it('when a use is in progress, shows "In progress", its duration so far, and "-" for its end, distance and overtime', async () => {
    await openMyTrips(json(200, [IN_PROGRESS]))

    const [item] = await listedTrips()
    expect(within(item).getByText('In progress')).toBeInTheDocument()
    expect(field(item, 'trip-start')).toBe('11 Dec 2026, 10:00')
    expect(field(item, 'trip-end')).toBe('-')
    expect(field(item, 'trip-duration')).toBe('12 min')
    expect(field(item, 'trip-distance')).toBe('-')
    expect(field(item, 'trip-overtime')).toBe('-')
  })

  it('when a use is a whole number of km, shows its distance with one decimal: 3.0 km', async () => {
    await openMyTrips(json(200, [{ ...ENDED, distanceKm: 3 }]))

    const [item] = await listedTrips()
    expect(field(item, 'trip-distance')).toBe('3.0 km')
  })

  it.each([
    [2, '€2.00'],
    [2.5, '€2.50'],
    [0, '€0.00'],
  ])('when the overtime charged to the chain is %s, shows it as %s', async (overtimeCharge, shown) => {
    await openMyTrips(json(200, [{ ...ENDED, overtimeCharge }]))

    const [item] = await listedTrips()
    expect(field(item, 'trip-overtime')).toBe(shown)
  })

  it('when a use is in winter, shows its start and its end in Lisbon time (UTC+0)', async () => {
    await openMyTrips(json(200, [ENDED]))

    const [item] = await listedTrips()
    expect(field(item, 'trip-start')).toBe('10 Dec 2026, 20:00')
    expect(field(item, 'trip-end')).toBe('10 Dec 2026, 20:40')
  })

  it('when a use is in summer, shows its start and its end in Lisbon time (UTC+1)', async () => {
    // The tests run in America/New_York: 20:00 UTC is 16:00 there, and 21:00 in Lisbon.
    await openMyTrips(json(200, [{ ...ENDED, startedAt: '2026-07-10T20:00:00Z', endedAt: '2026-07-10T20:40:00Z' }]))

    const [item] = await listedTrips()
    expect(field(item, 'trip-start')).toBe('10 Jul 2026, 21:00')
    expect(field(item, 'trip-end')).toBe('10 Jul 2026, 21:40')
  })

  it('when the courier has no uses, says so', async () => {
    await openMyTrips(json(200, []))

    expect(screen.getByText('You have no uses yet.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'My trips' })).not.toBeInTheDocument()
  })

  it('while the uses are loading, says so', () => {
    stubApi({ [BOOKINGS]: () => new Promise(() => {}) })
    loggedInAs('COURIER')
    renderAt('/my-trips')

    expect(screen.getByText('Loading your trips…')).toBeInTheDocument()
  })

  it('when the uses cannot be loaded, says so in an alert', async () => {
    await openMyTrips(json(500, { title: 'Internal Server Error', status: 500 }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Your trips could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ [BOOKINGS]: json(401, { status: 401 }) })
    loggedInAs('COURIER')
    renderAt('/my-trips')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it('when the page opens, calls the API with the token of the courier, so that only their uses come back', async () => {
    await openMyTrips(json(200, []))

    const [, request] = fetch.mock.calls.find(([url]) => url === BOOKINGS)
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
  })

  it('when another role opens the page, shows the forbidden page and does not call the API', () => {
    stubApi()
    loggedInAs('OPERATOR')
    renderAt('/my-trips')

    expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalledWith(BOOKINGS, expect.anything())
  })
})
