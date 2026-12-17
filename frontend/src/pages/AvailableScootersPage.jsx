import { useEffect, useRef, useState } from 'react'
import { ListFilter, MapPin, Scooter, Search } from 'lucide-react'
import { PageHeader } from '../components/UI'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import './AvailableScootersPage.css'

/** The courier's active booking, a reservation or a use: a list of at most one (BR4). */
const ACTIVE_BOOKING = '/api/v1/bookings?active=true'

const LOAD_FAILED = 'The scooters could not be loaded. Try again.'
const ORDERS_FAILED = 'The delivery orders could not be loaded. Try again.'
const ORDER_REQUIRED = 'Choose the delivery order first.'
const START_FAILED = 'The use could not be started. Try again.'
const RESERVATION_FAILED = 'Your reservation could not be loaded. Reload the page.'
const RESERVE_FAILED = 'The scooter could not be reserved. Try again.'
const CANCEL_FAILED = 'The reservation could not be cancelled. Try again.'

const TYPE_NAMES = { STANDARD: 'Standard', LONG_RANGE: 'Long range' }

/** An order as the courier chooses it: its address and the distance the platform computed (HE-215). */
function orderLabel(order) {
  return `${order.deliveryAddress} (${Number(order.deliveryDistanceKm).toFixed(2)} km)`
}

/** BR2: the platform says whether an order is within the delivery radius; an answer without it is not a warning. */
function beyondRadius(order) {
  return order?.withinDeliveryRadius === false
}

/** The colour of the battery bar: low below 30 %, medium below 60 %. Only a visual hint. */
function batteryLevel(percent) {
  if (percent < 30) {
    return 'low'
  }
  return percent < 60 ? 'medium' : 'high'
}

function ScooterCard({ scooter, onStart, onReserve, starting }) {
  return (
    <li className="panel scooter-card">
      <div className="scooter-main">
        <Scooter aria-hidden="true" />
        <span className="scooter-code" data-testid="scooter-code">
          {scooter.code}
        </span>
        <span className={`badge scooter-type ${scooter.type === 'LONG_RANGE' ? 'info' : ''}`}>
          {TYPE_NAMES[scooter.type]}
        </span>
      </div>
      <div className="scooter-battery">
        Battery
        <span className="battery-bar" aria-hidden="true">
          <span
            className={`battery-fill battery-${batteryLevel(scooter.batteryPercent)}`}
            style={{ width: `${scooter.batteryPercent}%` }}
          />
        </span>
        <span className="battery-percent">{`${scooter.batteryPercent}%`}</span>
      </div>
      <div className="scooter-actions">
        <button
          type="button"
          className="secondary"
          disabled={starting}
          aria-label={`Reserve ${scooter.code}`}
          onClick={() => onReserve(scooter.code)}
        >
          Reserve
        </button>
        <button
          type="button"
          disabled={starting}
          aria-label={`Start use of ${scooter.code}`}
          onClick={() => onStart(scooter.code)}
        >
          Start use
        </button>
      </div>
    </li>
  )
}

/**
 * The scooters a courier can take for a delivery (HE-183, API of HE-31): the courier chooses one of
 * the open delivery orders of their store (HE-215), whose distance the platform computed, and the API
 * answers with the available scooters of the courier's own store that have the range for it (BR1) and
 * are of a type that serves that distance (BR14). The courier
 * can then narrow the list by type, on the page, and start a use of one of them for the delivery
 * (HE-32): the platform unlocks it (BR12), or says which rule refuses it. The courier can also
 * reserve one of them for the delivery (HE-33), held for its validity (BR5), start the use of the
 * reservation (BR5), or cancel it while it is still valid (HE-38), which frees the scooter.
 */
export default function AvailableScootersPage({ title }) {
  /** The open delivery orders of the courier's store (HE-215); null until loaded. */
  const [orders, setOrders] = useState(null)
  const [orderId, setOrderId] = useState('')
  const [type, setType] = useState('')
  const [scooters, setScooters] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  /** The order of the list shown, sent when a use starts or a scooter is reserved. */
  const [searchedOrder, setSearchedOrder] = useState(null)
  const [starting, setStarting] = useState(false)
  const [started, setStarted] = useState(null)
  /** The courier's active reservation (HE-33): made here, or before the page was opened (HE-1466). */
  const [reserved, setReserved] = useState(null)
  /** The code of the scooter whose reservation the courier cancelled (HE-38), shown until the next search. */
  const [cancelled, setCancelled] = useState(null)
  /** The number of the last search, so that an older answer never replaces a newer one. */
  const lastSearch = useRef(0)

  /** Whether the page is still shown, so that a late answer does not change it. */
  const mounted = useRef(true)

  useEffect(() => {
    mounted.current = true
    void loadOrders()
    void loadReservation()
    return () => {
      mounted.current = false
      lastSearch.current = -1
    }
  }, [])

  /** Loads the open orders of the courier's store; an order taken meanwhile is no longer listed. */
  async function loadOrders() {
    try {
      const response = await apiFetch('/api/v1/orders?open=true')
      if (response.status === 401 || !mounted.current) {
        return
      }
      if (!response.ok) {
        throw new Error(ORDERS_FAILED)
      }
      const list = await response.json()
      if (mounted.current) {
        setOrders(list)
        setOrderId((chosen) => (list.some((order) => String(order.id) === chosen) ? chosen : ''))
      }
    } catch {
      if (mounted.current) {
        setOrders(null)
        setError(ORDERS_FAILED)
      }
    }
  }

  /**
   * Loads the reservation the courier already has (HE-1466), to start its use or cancel it: any other
   * booking is refused while it is valid (BR4). A use in progress is shown by My use, not here.
   */
  async function loadReservation() {
    try {
      const response = await apiFetch(ACTIVE_BOOKING)
      if (response.status === 401 || !mounted.current) {
        return
      }
      if (!response.ok) {
        throw new Error(RESERVATION_FAILED)
      }
      const [active] = await response.json()
      if (mounted.current && active?.status === 'RESERVED') {
        setReserved(active)
      }
    } catch {
      if (mounted.current) {
        setError(RESERVATION_FAILED)
      }
    }
  }

  async function search(event) {
    event.preventDefault()
    if (orderId === '') {
      setError(ORDER_REQUIRED)
      setScooters(null)
      return
    }
    const searchNumber = lastSearch.current + 1
    lastSearch.current = searchNumber
    setError(null)
    setStarted(null)
    setCancelled(null)
    setBusy(true)
    try {
      const response = await apiFetch(`/api/v1/scooters?available=true&orderId=${encodeURIComponent(orderId)}`)
      if (response.status === 401) {
        return
      }
      if (!response.ok) {
        throw new Error(LOAD_FAILED)
      }
      const list = await response.json()
      if (lastSearch.current === searchNumber) {
        setScooters(list)
        setSearchedOrder(Number(orderId))
      }
    } catch {
      if (lastSearch.current === searchNumber) {
        setScooters(null)
        setError(LOAD_FAILED)
      }
    } finally {
      if (lastSearch.current === searchNumber) {
        setBusy(false)
      }
    }
  }

  /**
   * A use starts for the order of the list shown: once the courier chooses another order, that list
   * no longer fits the delivery, so it goes until the next search.
   */
  function changeOrder(value) {
    setOrderId(value)
    if (scooters !== null) {
      lastSearch.current += 1
      setScooters(null)
      setSearchedOrder(null)
      setBusy(false)
    }
  }

  /**
   * Posts a booking request. Resolves to the answer, or to null when nothing was made and the
   * courier has been told why.
   */
  async function postBooking(path, body, failed, onRefused = () => {}) {
    setError(null)
    setStarting(true)
    try {
      const response = await sendJson(path, 'POST', body)
      if (response.status === 401) {
        return null
      }
      if (!response.ok) {
        onRefused(response.status)
        setError(await problemMessage(response, failed))
        return null
      }
      return await response.json()
    } catch {
      setError(failed)
      return null
    } finally {
      setStarting(false)
    }
  }

  /**
   * Sends the courier's request for one scooter of the list (HE-32 starts a use, HE-33 makes a
   * reservation), for the order of the search (HE-215). An order that no longer exists (404) or that
   * another courier took (409) is no longer listed once the orders are loaded again.
   */
  async function sendBooking(code, { path, failed }) {
    return postBooking(path, { scooterCode: code, orderId: searchedOrder }, failed, (status) => {
      if (status === 404 || status === 409) {
        void loadOrders()
      }
    })
  }

  /** After a booking, its order is taken: the orders are loaded again and none is chosen. */
  function afterBooking() {
    setOrderId('')
    setScooters(null)
    setSearchedOrder(null)
    void loadOrders()
  }

  /**
   * The courier starts the use of the scooter reserved for the delivery (HE-33, BR5). The reservation
   * keeps the delivery it was checked for, so only the scooter is sent and no address is asked. A 409
   * means the reservation is no longer valid, so it is no longer shown.
   */
  async function startReservedUse(code) {
    const use = await postBooking('/api/v1/bookings', { scooterCode: code }, START_FAILED, (status) => {
      if (status === 409) {
        setReserved(null)
      }
    })
    if (use) {
      setStarted(use)
      setReserved(null)
      setScooters(null)
    }
  }

  /**
   * The courier cancels the reservation held for the delivery (HE-38, BR5). A 404 or a 409 means the
   * reservation is no longer held (it expired or became a use), so it is no longer shown.
   */
  async function cancelReservation(reservation) {
    setError(null)
    setStarting(true)
    try {
      const response = await apiFetch(`/api/v1/bookings/reservations/${reservation.id}`, { method: 'DELETE' })
      if (response.status === 401) {
        return
      }
      if (!response.ok) {
        if (response.status === 404 || response.status === 409) {
          setReserved(null)
          void loadOrders()
        }
        setError(await problemMessage(response, CANCEL_FAILED))
        return
      }
      setReserved(null)
      setCancelled(reservation.scooterCode)
      // The order of the cancelled reservation is open again, so the list is loaded again.
      void loadOrders()
    } catch {
      setError(CANCEL_FAILED)
    } finally {
      setStarting(false)
    }
  }

  async function startUse(code) {
    const use = await sendBooking(code, { path: '/api/v1/bookings', failed: START_FAILED })
    if (use) {
      setStarted(use)
      setReserved(null)
      afterBooking()
    }
  }

  async function reserveScooter(code) {
    const reservation = await sendBooking(code, { path: '/api/v1/bookings/reservations', failed: RESERVE_FAILED })
    if (reservation) {
      setReserved(reservation)
      setStarted(null)
      afterBooking()
    }
  }

  const chosenOrder = (orders ?? []).find((order) => String(order.id) === orderId)
  const outsideRadius = beyondRadius(chosenOrder)

  const shown = scooters === null ? [] : scooters.filter((scooter) => type === '' || scooter.type === type)

  return (
    <section className="available-scooters">
      <PageHeader
        title={title}
        description="Find a scooter at your store with enough range for the delivery."
        illustrated
      />
      <form className="panel scooter-search" onSubmit={search} noValidate>
        <div className="field">
          <label htmlFor="delivery-order">
            <MapPin aria-hidden="true" />
            Delivery order
          </label>
          <select
            id="delivery-order"
            data-testid="delivery-order"
            aria-describedby={outsideRadius ? 'order-hint order-beyond-radius' : 'order-hint'}
            value={orderId}
            onChange={(event) => changeOrder(event.target.value)}
          >
            <option value="">Choose an order</option>
            {(orders ?? []).map((order) => (
              <option key={order.id} value={String(order.id)}>
                {orderLabel(order)}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="scooter-type">
            <ListFilter aria-hidden="true" />
            Type
          </label>
          <select id="scooter-type" value={type} onChange={(event) => setType(event.target.value)}>
            <option value="">All</option>
            <option value="STANDARD">Standard</option>
            <option value="LONG_RANGE">Long range</option>
          </select>
        </div>
        <button type="submit" disabled={busy || outsideRadius}>
          <Search aria-hidden="true" /> Search
        </button>
        <button type="button" className="secondary" onClick={() => loadOrders()}>
          Refresh orders
        </button>
        <p id="order-hint" className="hint">
          Choose the order to deliver. The search shows the scooters with enough range for it.
        </p>
        {outsideRadius && (
          <p id="order-beyond-radius" role="alert" className="error" data-testid="order-beyond-radius">
            {`This order is ${Number(chosenOrder.deliveryDistanceKm).toFixed(2)} km from the store, beyond the delivery radius of ${Number(chosenOrder.deliveryRadiusKm)} km (BR2). No scooter can be used for it.`}
          </p>
        )}
      </form>
      {orders !== null && orders.length === 0 && (
        <p className="panel hint" data-testid="orders-empty">
          No delivery order is waiting at your store.
        </p>
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {started && (
        <p role="status" className="notice" data-testid="use-started">
          {`Use of ${started.scooterCode} started: the scooter is unlocked.`}
        </p>
      )}
      {reserved && (
        <div className="panel reservation-made-row">
          <p role="status" className="reservation-made" data-testid="reservation-made">
            {`Reservation of ${reserved.scooterCode} made: the scooter is held for you.`}
          </p>
          <button
            type="button"
            disabled={starting}
            aria-label={`Start use of ${reserved.scooterCode}`}
            onClick={() => startReservedUse(reserved.scooterCode)}
          >
            Start use
          </button>
          <button
            type="button"
            className="secondary"
            disabled={starting}
            aria-label={`Cancel reservation of ${reserved.scooterCode}`}
            onClick={() => cancelReservation(reserved)}
          >
            Cancel reservation
          </button>
        </div>
      )}
      {cancelled && (
        <p role="status" className="notice" data-testid="reservation-cancelled">
          {`Reservation of ${cancelled} cancelled: the scooter is available again.`}
        </p>
      )}
      {scooters !== null && scooters.length === 0 && (
        <p className="panel hint">No scooter is available for this delivery.</p>
      )}
      {scooters !== null && scooters.length > 0 && shown.length === 0 && (
        <p className="panel hint">No scooter of this type is available for this delivery.</p>
      )}
      {shown.length > 0 && (
        <ul aria-label="Available scooters" className="scooter-list">
          {shown.map((scooter) => (
            <ScooterCard
              key={scooter.code}
              scooter={scooter}
              onStart={startUse}
              onReserve={reserveScooter}
              starting={starting}
            />
          ))}
        </ul>
      )}
    </section>
  )
}
