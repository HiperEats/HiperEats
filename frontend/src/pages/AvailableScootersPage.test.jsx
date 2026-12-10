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

  it.each(['1.005', '0.001'])(
    'when the distance "%s" has more than 2 decimal places, says so and does not call the API',
    async (distance) => {
      await openPage()

      searchFor(distance)

      expect(screen.getByRole('alert')).toHaveTextContent(
        'Enter the delivery distance with at most 2 decimal places (for example 1.25 km).',
      )
      expect(fetch).not.toHaveBeenCalledWith(expect.stringContaining('/api/v1/scooters'), expect.anything())
    },
  )

  it('accepts a distance with 2 decimal places, in steps of 0.01 km', async () => {
    await openPage({ '/api/v1/scooters?available=true&deliveryDistanceKm=1.25': json(200, [SC001]) })

    expect(screen.getByLabelText('Delivery distance (km)')).toHaveAttribute('step', '0.01')
    searchFor('1.25')

    expect(await screen.findByRole('list', { name: 'Available scooters' })).toBeInTheDocument()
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

  describe('start a use (HE-32)', () => {
    const BOOKINGS = '/api/v1/bookings'

    async function listFor(responses) {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]), ...responses })
      fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: ' Rua Direita 10 ' } })
      searchFor('1.5')
      await screen.findByRole('list', { name: 'Available scooters' })
    }

    it('when the courier starts a use, sends the scooter, the address and the distance, and says it is unlocked', async () => {
      await listFor({
        [BOOKINGS]: json(201, { id: 42, scooterCode: 'SC-002', status: 'IN_USE' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-002' }))

      expect(await screen.findByTestId('use-started')).toHaveTextContent(
        'Use of SC-002 started: the scooter is unlocked.',
      )
      const [, request] = fetch.mock.calls.find(([url]) => url === BOOKINGS)
      expect(request.method).toBe('POST')
      expect(JSON.parse(request.body)).toEqual({
        scooterCode: 'SC-002',
        deliveryAddress: 'Rua Direita 10',
        deliveryDistanceKm: 1.5,
      })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery address')).toHaveValue('')
    })

    it('when a business rule refuses the use, shows the reason the backend gives', async () => {
      await listFor({
        [BOOKINGS]: json(422, { status: 422, rule: 'BR3', detail: 'The courier is not on shift' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The courier is not on shift')
      expect(screen.queryByTestId('use-started')).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery address')).toHaveValue(' Rua Direita 10 ')
    })

    it('when the answer has no reason, says the use could not be started', async () => {
      await listFor({ [BOOKINGS]: json(500, null) })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The use could not be started. Try again.')
    })

    it('without a delivery address, asks for it and does not call the API', async () => {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001]) })
      searchFor('1.5')
      await screen.findByRole('list', { name: 'Available scooters' })

      fireEvent.click(screen.getByRole('button', { name: 'Start use of SC-001' }))

      expect(screen.getByRole('alert')).toHaveTextContent('Enter the delivery address before starting a use.')
      expect(fetch).not.toHaveBeenCalledWith(BOOKINGS, expect.anything())
    })

    it('when the courier changes the distance after searching, hides the list until the next search', async () => {
      await listFor({})

      fireEvent.change(screen.getByLabelText('Delivery distance (km)'), { target: { value: '2.5' } })

      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Start use of SC-001' })).not.toBeInTheDocument()
      expect(fetch).not.toHaveBeenCalledWith('/api/v1/bookings', expect.anything())
    })
  })

  describe('reserve a scooter (HE-33)', () => {
    const RESERVATIONS = '/api/v1/bookings/reservations'

    async function listFor(responses) {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001, SC002]), ...responses })
      fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: ' Rua Direita 10 ' } })
      searchFor('1.5')
      await screen.findByRole('list', { name: 'Available scooters' })
    }

    it('when the courier reserves a scooter, sends the scooter, the address and the distance, and says it is held for them', async () => {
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
      expect(JSON.parse(request.body)).toEqual({
        scooterCode: 'SC-002',
        deliveryAddress: 'Rua Direita 10',
        deliveryDistanceKm: 1.5,
      })
      expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
      expect(screen.queryByRole('list', { name: 'Available scooters' })).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery address')).toHaveValue('')
    })

    it('when a business rule refuses the reservation, shows the reason the backend gives', async () => {
      await listFor({
        [RESERVATIONS]: json(422, { status: 422, rule: 'BR4', detail: 'The courier already has an active booking' }),
      })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The courier already has an active booking')
      expect(screen.queryByTestId('reservation-made')).not.toBeInTheDocument()
      expect(screen.getByLabelText('Delivery address')).toHaveValue(' Rua Direita 10 ')
    })

    it('when the answer has no reason, says the scooter could not be reserved', async () => {
      await listFor({ [RESERVATIONS]: json(500, null) })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-001' }))

      expect(await screen.findByRole('alert')).toHaveTextContent('The scooter could not be reserved. Try again.')
    })

    it('without a delivery address, asks for it and does not call the API', async () => {
      await openPage({ [AVAILABLE_FOR_1_5_KM]: json(200, [SC001]) })
      searchFor('1.5')
      await screen.findByRole('list', { name: 'Available scooters' })

      fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-001' }))

      expect(screen.getByRole('alert')).toHaveTextContent('Enter the delivery address before reserving a scooter.')
      expect(fetch).not.toHaveBeenCalledWith(RESERVATIONS, expect.anything())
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
        fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: 'Rua Direita 10' } })
        searchFor('1.5')
        await screen.findByRole('list', { name: 'Available scooters' })
        fireEvent.click(screen.getByRole('button', { name: 'Reserve SC-002' }))
        await screen.findByTestId('reservation-made')
      }

      it('when the courier starts the use of the reservation, sends only the scooter, without asking for the address, and says it is unlocked', async () => {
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
      fireEvent.change(screen.getByLabelText('Delivery address'), { target: { value: 'Rua Direita 10' } })
      searchFor('1.5')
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
})
