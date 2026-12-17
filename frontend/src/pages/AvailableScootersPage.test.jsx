import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The open delivery orders of the courier's store (HE-215). */
const ORDERS = '/api/v1/orders?open=true'
const ORDER_7 = {
  id: 7,
  deliveryAddress: 'Rua Direita 10, Aveiro',
  deliveryDistanceKm: 1.5,
  createdAt: '2026-12-18T12:00:00Z',
}
const ORDER_8 = {
  id: 8,
  deliveryAddress: 'Rua Nova 3, Aveiro',
  deliveryDistanceKm: 2.25,
  createdAt: '2026-12-18T12:01:00Z',
}

/** Orders next to the delivery radius of 3 km (BR2), as the platform says: 3.00 km is accepted, 3.01 km is not (HE-1464). */
const ORDER_AT_RADIUS = {
  id: 9,
  deliveryAddress: 'Rua do Limite 3, Aveiro',
  deliveryDistanceKm: 3,
  deliveryRadiusKm: 3,
  withinDeliveryRadius: true,
  createdAt: '2026-12-18T12:02:00Z',
}
const ORDER_BEYOND_RADIUS = {
  id: 10,
  deliveryAddress: 'Rua Longe 99, Aveiro',
  deliveryDistanceKm: 3.23,
  deliveryRadiusKm: 3,
  withinDeliveryRadius: false,
  createdAt: '2026-12-18T12:03:00Z',
}

/** The active booking of the courier (a reservation or a use); none in most tests. */
const ACTIVE_BOOKING = '/api/v1/bookings?active=true'

/** The API of HE-31 for order 7 (1.5 km away); the store is the courier's own, so none is sent. */
const AVAILABLE_FOR_1_5_KM = '/api/v1/scooters?available=true&orderId=7'

const SC001 = { code: 'SC-001', type: 'STANDARD', batteryPercent: 80 }
const SC002 = { code: 'SC-002', type: 'LONG_RANGE', batteryPercent: 55 }

/** Each call gets a fresh answer: the orders are loaded again after every booking. */
function ordersAnswer(orders) {
  return () => json(200, orders)
}

async function openPage(responses = {}) {
  stubApi({ [ORDERS]: ordersAnswer([ORDER_7, ORDER_8]), [ACTIVE_BOOKING]: () => json(200, []), ...responses })
  loggedInAs('COURIER')
  renderAt('/available-scooters')
  await screen.findByRole('heading', { name: 'Available scooters' })
}

/** The courier chooses an open order of the store and searches. */
async function searchFor(orderId = '7') {
  await screen.findByRole('option', { name: 'Rua Direita 10, Aveiro (1.50 km)' })
  fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: orderId } })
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

    await searchFor()

    const list = await screen.findByRole('list', { name: 'Available scooters' })
    const [first, second] = within(list).getAllByRole('listitem')
    expect(within(first).getByText('SC-001')).toBeInTheDocument()
    expect(within(first).getByText('Standard')).toBeInTheDocument()
    expect(within(first).getByText('80%')).toBeInTheDocument()
    expect(within(second).getByText('SC-002')).toBeInTheDocument()
    expect(within(second).getByText('Long range')).toBeInTheDocument()
    expect(within(second).getByText('55%')).toBeInTheDocument()
  })

  it('calls the API of HE-31 with the order and the token of the courier, and no store', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, []) })

    await searchFor()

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
    await searchFor()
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

    await searchFor()

    expect(await screen.findByText('No scooter is available for this delivery.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
  })

  it('when no scooter of the chosen type is available, says so', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001]) })
    await searchFor()
    await screen.findByRole('list', { name: 'Available scooters' })

    fireEvent.change(screen.getByLabelText('Type'), { target: { value: 'LONG_RANGE' } })

    expect(screen.getByText('No scooter of this type is available for this delivery.')).toBeInTheDocument()
  })

  describe('delivery orders (HE-215)', () => {
    it('lists the open orders of the store with the address and the distance the platform computed', async () => {
      await openPage()

      expect(await screen.findByRole('option', { name: 'Rua Direita 10, Aveiro (1.50 km)' })).toBeInTheDocument()
      expect(screen.getByRole('option', { name: 'Rua Nova 3, Aveiro (2.25 km)' })).toBeInTheDocument()
      expect(screen.queryByLabelText('Delivery distance (km)')).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Delivery address')).not.toBeInTheDocument()
    })

    it('without an order chosen, asks for one and does not call the API of HE-31', async () => {
      await openPage()
      await screen.findByRole('option', { name: 'Rua Direita 10, Aveiro (1.50 km)' })

      fireEvent.click(screen.getByRole('button', { name: 'Search' }))

      expect(screen.getByRole('alert')).toHaveTextContent('Choose the delivery order first.')
      expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
    })

    it('when the store has no open order, says so', async () => {
      await openPage({ [ORDERS]: ordersAnswer([]) })

      expect(await screen.findByTestId('orders-empty')).toHaveTextContent('No delivery order is waiting at your store.')
    })

    it('when the orders cannot be loaded, says so', async () => {
      await openPage({ [ORDERS]: () => json(500, { status: 500 }) })

      expect(await screen.findByRole('alert')).toHaveTextContent('The delivery orders could not be loaded. Try again.')
    })

    it('when the courier refreshes the orders, a new order is listed', async () => {
      let orders = [ORDER_7]
      await openPage({ [ORDERS]: () => json(200, orders) })
      await screen.findByRole('option', { name: 'Rua Direita 10, Aveiro (1.50 km)' })

      orders = [ORDER_7, ORDER_8]
      fireEvent.click(screen.getByRole('button', { name: 'Refresh orders' }))

      expect(await screen.findByRole('option', { name: 'Rua Nova 3, Aveiro (2.25 km)' })).toBeInTheDocument()
    })
  })

  describe('orders beyond the delivery radius (HE-1464, BR2)', () => {
    const BOTH = { [ORDERS]: ordersAnswer([ORDER_AT_RADIUS, ORDER_BEYOND_RADIUS]) }

    it('when the chosen order is beyond the radius, says so before searching and does not allow the search', async () => {
      await openPage(BOTH)
      await screen.findByRole('option', { name: 'Rua Longe 99, Aveiro (3.23 km)' })

      fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: '10' } })

      expect(screen.getByTestId('order-beyond-radius')).toHaveTextContent(
        'This order is 3.23 km from the store, beyond the delivery radius of 3 km (BR2). No scooter can be used for it.',
      )
      expect(screen.getByLabelText('Delivery order')).toHaveAccessibleDescription(/beyond the delivery radius of 3 km/)
      expect(screen.getByRole('button', { name: 'Search' })).toBeDisabled()
      expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
    })

    it('an order exactly at the radius is accepted: no warning and the search works', async () => {
      await openPage({
        ...BOTH,
        '/api/v1/scooters?available=true&orderId=9': json(200, [SC002]),
      })
      await screen.findByRole('option', { name: 'Rua do Limite 3, Aveiro (3.00 km)' })

      fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: '9' } })

      expect(screen.queryByTestId('order-beyond-radius')).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Search' })).toBeEnabled()
      fireEvent.click(screen.getByRole('button', { name: 'Search' }))
      expect(await screen.findByText('SC-002')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Start use of SC-002' })).toBeEnabled()
    })

    it('choosing another order within the radius removes the warning', async () => {
      await openPage(BOTH)
      await screen.findByRole('option', { name: 'Rua Longe 99, Aveiro (3.23 km)' })
      fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: '10' } })

      fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: '9' } })

      expect(screen.queryByTestId('order-beyond-radius')).not.toBeInTheDocument()
      expect(screen.getByRole('button', { name: 'Search' })).toBeEnabled()
    })
  })

  it('when the scooters cannot be loaded, says so', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(500, { status: 500 }) })

    await searchFor()

    expect(await screen.findByRole('alert')).toHaveTextContent('The scooters could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    await openPage({ [AVAILABLE_FOR_1_5_KM]: json(401, { status: 401 }) })

    await searchFor()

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

  describe('start a use (HE-32)', () => {
    const BOOKINGS = '/api/v1/bookings'

    async function listFor(responses) {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]), ...responses })
      await searchFor()
      await screen.findByRole('list', { name: 'Available scooters' })
    }

    it('when the courier starts a use, sends the scooter and the order, and says it is unlocked', async () => {
      await listFor({
        [BOOKINGS]: json(201, { id: 42, scooterCode: 'SC-002', status: 'IN_USE' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-002' }))

      expect(await screen.findByTestId('use-started')).toHaveTextContent(
        'Use of SC-002 started: the scooter is unlocked.',
      )
      const [, request] = fetch.mock.calls.find(([url]) => url === BOOKINGS)
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ scooterCode: 'SC-002', orderId: 7 })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery order')).toHaveValue('')
    })

    it('when another courier has taken the order, says so and loads the orders again', async () => {
      await listFor({
        [BOOKINGS]: json(409, { status: 409, detail: 'Delivery order 7 is already taken' }),
      })
      const loadsBefore = fetch.mock.calls.filter(([url]) => url === ORDERS).length

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Delivery order 7 is already taken')
      await vi.waitFor(() =>
        expect(fetch.mock.calls.filter(([url]) => url === ORDERS).length).toBeGreaterThan(loadsBefore),
      )
    })

    it('when a business rule refuses the use, shows the reason the backend gives', async () => {
      await listFor({
        [BOOKINGS]: json(422, { status: 422, rule: 'BR3', detail: 'The courier is not on shift' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The courier is not on shift')
      expect(screen.queryByTestId('use-started')).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery order')).toHaveValue('7')
    })

    it('when the answer has no reason, says the use could not be started', async () => {
      await listFor({ [BOOKINGS]: json(500, null) })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The use could not be started. Try again.')
    })

    it('when the courier chooses another order after searching, hides the list until the next search', async () => {
      await listFor({})

      fireEvent.change(screen.getByLabelText('Delivery order'), { target: { value: '8' } })

      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Start use of SC-001' })).not.toBeInTheDocument()
      expect(fetch).not.toHaveBeenCalledWith('/api/v1/bookings', expect.anything())
    })
  })

  describe('reserve a scooter (HE-33)', () => {
    const RESERVATIONS = '/api/v1/bookings/reservations'

    async function listFor(responses) {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]), ...responses })
      await searchFor()
      await screen.findByRole('list', { name: 'Available scooters' })
    }

    it('when the courier reserves a scooter, sends the scooter and the order, and says it is held for them', async () => {
      await listFor({
        [RESERVATIONS]: json(201, {
          id: 43,
          scooterCode: 'SC-002',
          status: 'RESERVED',
          deliveryAddress: 'Rua Direita 10',
          deliveryDistanceKm: 1.5,
        }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-002' }))

      expect(await screen.findByTestId('reservation-made')).toHaveTextContent(
        'Reservation of SC-002 made: the scooter is held for you.',
      )
      const [, request] = fetch.mock.calls.find(([url]) => url === RESERVATIONS)
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({ scooterCode: 'SC-002', orderId: 7 })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery order')).toHaveValue('')
    })

    it('when a business rule refuses the reservation, shows the reason the backend gives', async () => {
      await listFor({
        [RESERVATIONS]: json(422, { status: 422, rule: 'BR4', detail: 'The courier already has an active booking' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The courier already has an active booking')
      expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery order')).toHaveValue('7')
    })

    it('when the answer has no reason, says the scooter could not be reserved', async () => {
      await listFor({ [RESERVATIONS]: json(500, null) })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The scooter could not be reserved. Try again.')
    })

    describe('start the use of the reservation (HE-33, BR5)', () => {
      const BOOKINGS = '/api/v1/bookings'

      /** The courier reserves SC-002 for the delivery; the reservation is shown, the list is not. */
      async function reserveSc002(responses) {
        await openPage({
          [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]),
          [RESERVATIONS]: json(201, {
            id: 43,
            scooterCode: 'SC-002',
            status: 'RESERVED',
            deliveryAddress: 'Rua Direita 10',
            deliveryDistanceKm: 1.5,
          }),
          ...responses,
        })
        await searchFor()
        await screen.findByRole('list', { name: 'Available scooters' })
        fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-002' }))
        await screen.findByTestId('reservation-made')
      }

      it('when the courier starts the use of the reservation, sends only the scooter, without an order, and says it is unlocked', async () => {
        await reserveSc002({ [BOOKINGS]: json(201, { id: 43, scooterCode: 'SC-002', status: 'IN_USE' }) })

        fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-002' }))

        expect(await screen.findByTestId('use-started')).toHaveTextContent(
          'Use of SC-002 started: the scooter is unlocked.',
        )
        const [, request] = fetch.mock.calls.find(([url]) => url === BOOKINGS)
        expect(request.method).toBe('POST')
        expect(JSON.parse(request.body)).toEqual({ scooterCode: 'SC-002' })
        expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      })

      it('when the reservation has expired, says so, does not say the use started and no longer shows the reservation', async () => {
        await reserveSc002({
          [BOOKINGS]: json(409, {
            status: 409,
            title: 'Reservation expired',
            detail: 'Your reservation of scooter SC-002 has expired; reserve it again or choose another scooter',
            rule: 'BR5',
          }),
        })

        fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-002' }))

        expect(await screen.findByRole('alert')).toHaveTextContent('Your reservation of scooter SC-002 has expired')
        expect(screen.queryByTestId('use-started')).not.toBeInTheDocument()
        expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      })
    })
  })

  describe('cancel the reservation (HE-38, BR5)', () => {
    const RESERVATIONS = '/api/v1/bookings/reservations'
    const CANCEL_43 = '/api/v1/bookings/reservations/43'

    /** The courier reserves SC-002 for the delivery; the reservation is shown with its cancel button. */
    async function reserveSc002(responses) {
      await openPage({
        [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]),
        [RESERVATIONS]: json(201, { id: 43, scooterCode: 'SC-002', status: 'RESERVED' }),
        ...responses,
      })
      await searchFor()
      await screen.findByRole('list', { name: 'Available scooters' })
      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-002' }))
      await screen.findByTestId('reservation-made')
    }

    it('when the courier cancels the reservation, sends the cancellation and says the scooter is available again', async () => {
      await reserveSc002({ [CANCEL_43]: json(200, { id: 43, scooterCode: 'SC-002', status: 'CANCELLED' }) })

      fireEvent.click(screen.getByRole('button', { name: 'Cancel reservation of SC-002' }))

      expect(await screen.findByTestId('reservation-cancelled')).toHaveTextContent(
        'Reservation of SC-002 cancelled: the scooter is available again.',
      )
      expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      const [, request] = fetch.mock.calls.find(([url]) => url === CANCEL_43)
      expect(request.method).toBe('DELETE')
    })

    it('when the courier cancels the reservation, loads the open orders again, as its order is open again', async () => {
      await reserveSc002({ [CANCEL_43]: json(200, { id: 43, scooterCode: 'SC-002', status: 'CANCELLED' }) })
      const loadsBefore = fetch.mock.calls.filter(([url]) => url === ORDERS).length

      fireEvent.click(screen.getByRole('button', { name: 'Cancel reservation of SC-002' }))

      await screen.findByTestId('reservation-cancelled')
      await vi.waitFor(() => expect(fetch.mock.calls.filter(([url]) => url === ORDERS).length).toBe(loadsBefore + 1))
    })

    it('when the reservation is no longer valid, says so and no longer shows it as reserved', async () => {
      await reserveSc002({
        [CANCEL_43]: json(409, {
          status: 409,
          title: 'Reservation no longer active',
          detail: 'Reservation 43 is no longer active',
          rule: 'BR5',
        }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Cancel reservation of SC-002' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('Reservation 43 is no longer active')
      expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      expect(screen.queryByTestId('reservation-cancelled')).not.toBeInTheDocument()
    })

    it('when the answer has no reason, says the reservation could not be cancelled and keeps it shown', async () => {
      await reserveSc002({ [CANCEL_43]: json(500, null) })

      fireEvent.click(screen.getByRole('button', { name: 'Cancel reservation of SC-002' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The reservation could not be cancelled. Try again.')
      expect(screen.getByTestId('reservation-made')).toBeInTheDocument()
    })
  })

  describe('a reservation made before the page was opened (HE-1466)', () => {
    const RESERVED = { id: 43, scooterCode: 'SC-002', status: 'RESERVED' }

    it('shows the reservation, to start its use', async () => {
      await openPage({
        [ACTIVE_BOOKING]: () => json(200, [RESERVED]),
        '/api/v1/bookings': json(201, { id: 43, scooterCode: 'SC-002', status: 'IN_USE' }),
      })

      expect(await screen.findByTestId('reservation-made')).toHaveTextContent(
        'Reservation of SC-002 made: the scooter is held for you.',
      )
      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-002' }))

      expect(await screen.findByTestId('use-started')).toHaveTextContent(
        'Use of SC-002 started: the scooter is unlocked.',
      )
    })

    it('shows the reservation, to cancel it', async () => {
      const cancel = '/api/v1/bookings/reservations/43'
      await openPage({
        [ACTIVE_BOOKING]: () => json(200, [RESERVED]),
        [cancel]: json(200, { ...RESERVED, status: 'CANCELLED' }),
      })

      fireEvent.click(await screen.findByRole('button', { name: 'Cancel reservation of SC-002' }))

      expect(await screen.findByTestId('reservation-cancelled')).toBeInTheDocument()
      expect(fetch.mock.calls.find(([url]) => url === cancel)[1].method).toBe('DELETE')
    })

    it('when the courier searches, keeps the reservation shown, as it is still active', async () => {
      await openPage({
        [ACTIVE_BOOKING]: () => json(200, [RESERVED]),
        [AVAILABLE_FOR_1_5_KM]: json(200, [SC001]),
      })
      await screen.findByTestId('reservation-made')

      await searchFor()

      await screen.findByRole('list', { name: 'Available scooters' })
      expect(screen.getByTestId('reservation-made')).toBeInTheDocument()
    })

    it('when the active booking is a use, shows no reservation', async () => {
      await openPage({ [ACTIVE_BOOKING]: () => json(200, [{ ...RESERVED, status: 'IN_USE' }]) })

      await screen.findByRole('option', { name: 'Rua Direita 10, Aveiro (1.50 km)' })
      expect(fetch).toHaveBeenCalledWith(ACTIVE_BOOKING, expect.anything())
      expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
    })

    it('when the active booking cannot be loaded, says so', async () => {
      await openPage({ [ACTIVE_BOOKING]: () => json(500, null) })

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'Your reservation could not be loaded. Reload the page.',
      )
    })
  })
})
