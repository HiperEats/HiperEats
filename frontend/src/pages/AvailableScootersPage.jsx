import { useEffect, useRef, useState } from 'react'
import { ListFilter, MapPin, Route, Scooter, Search } from 'lucide-react'
import { PageHeader } from '../components/UI'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import './AvailableScootersPage.css'

const LOAD_FAILED = 'The scooters could not be loaded. Try again.'
const INVALID_DISTANCE = 'Enter a delivery distance greater than 0 km.'
const TOO_MANY_DECIMALS = 'Enter the delivery distance with at most 2 decimal places (for example 1.25 km).'

/** The API keeps distances to the hundredth of a km (HE-32): "1.005" would be refused when the use starts. */
function hasAtMostTwoDecimals(value) {
  return /^\d*(\.\d{0,2})?$/.test(value.trim())
}
const ADDRESS_REQUIRED = 'Enter the delivery address before starting a use.'
const START_FAILED = 'The use could not be started. Try again.'
const RESERVE_ADDRESS_REQUIRED = 'Enter the delivery address before reserving a scooter.'
const RESERVE_FAILED = 'The scooter could not be reserved. Try again.'
const CANCEL_FAILED = 'The reservation could not be cancelled. Try again.'

const TYPE_NAMES = { STANDARD: 'Standard', LONG_RANGE: 'Long range' }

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
 * The scooters a courier can take for a delivery (HE-183, API of HE-31): the courier gives the
 * distance of the delivery, the API answers with the available scooters of the courier's own store
 * that have the range for it (BR1) and are of a type that serves that distance (BR14). The courier
 * can then narrow the list by type, on the page, and start a use of one of them for the delivery
 * (HE-32): the platform unlocks it (BR12), or says which rule refuses it. The courier can also
 * reserve one of them for the delivery (HE-33), held for its validity (BR5), start the use of the
 * reservation (BR5), or cancel it while it is still valid (HE-38), which frees the scooter.
 */
export default function AvailableScootersPage({ title }) {
  const [distance, setDistance] = useState('')
  const [type, setType] = useState('')
  const [scooters, setScooters] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const [address, setAddress] = useState('')
  /** The distance of the list shown, sent when a use starts or a scooter is reserved. */
  const [searchedKm, setSearchedKm] = useState(null)
  const [starting, setStarting] = useState(false)
  const [started, setStarted] = useState(null)
  /** The reservation made for the delivery (HE-33), shown until the next search. */
  const [reserved, setReserved] = useState(null)
  /** The code of the scooter whose reservation the courier cancelled (HE-38), shown until the next search. */
  const [cancelled, setCancelled] = useState(null)
  /** The number of the last search, so that an older answer never replaces a newer one. */
  const lastSearch = useRef(0)

  useEffect(
    () => () => {
      lastSearch.current = -1
    },
    [],
  )

  async function search(event) {
    event.preventDefault()
    const km = Number(distance)
    if (distance.trim() === '' || !(km > 0)) {
      setError(INVALID_DISTANCE)
      setScooters(null)
      return
    }
    if (!hasAtMostTwoDecimals(distance)) {
      setError(TOO_MANY_DECIMALS)
      setScooters(null)
      return
    }
    const searchNumber = lastSearch.current + 1
    lastSearch.current = searchNumber
    setError(null)
    setStarted(null)
    setReserved(null)
    setCancelled(null)
    setBusy(true)
    try {
      const response = await apiFetch(`/api/v1/scooters?available=true&deliveryDistanceKm=${encodeURIComponent(km)}`)
      if (response.status === 401) {
        return
      }
      if (!response.ok) {
        throw new Error(LOAD_FAILED)
      }
      const list = await response.json()
      if (lastSearch.current === searchNumber) {
        setScooters(list)
        setSearchedKm(km)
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
   * A use starts for the distance of the list shown: once the courier changes the distance, that
   * list no longer fits the delivery, so it goes until the next search.
   */
  function changeDistance(value) {
    setDistance(value)
    if (scooters !== null) {
      lastSearch.current += 1
      setScooters(null)
      setSearchedKm(null)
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
   * reservation), for the address and the distance of the search.
   */
  async function sendBooking(code, { path, addressRequired, failed }) {
    if (address.trim() === '') {
      setError(addressRequired)
      return null
    }
    return postBooking(
      path,
      { scooterCode: code, deliveryAddress: address.trim(), deliveryDistanceKm: searchedKm },
      failed,
    )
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
        }
        setError(await problemMessage(response, CANCEL_FAILED))
        return
      }
      setReserved(null)
      setCancelled(reservation.scooterCode)
    } catch {
      setError(CANCEL_FAILED)
    } finally {
      setStarting(false)
    }
  }

  async function startUse(code) {
    const use = await sendBooking(code, {
      path: '/api/v1/bookings',
      addressRequired: ADDRESS_REQUIRED,
      failed: START_FAILED,
    })
    if (use) {
      setStarted(use)
      setReserved(null)
      setAddress('')
      setScooters(null)
    }
  }

  async function reserveScooter(code) {
    const reservation = await sendBooking(code, {
      path: '/api/v1/bookings/reservations',
      addressRequired: RESERVE_ADDRESS_REQUIRED,
      failed: RESERVE_FAILED,
    })
    if (reservation) {
      setReserved(reservation)
      setStarted(null)
      setAddress('')
      setScooters(null)
    }
  }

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
          <label htmlFor="delivery-distance">
            <Route aria-hidden="true" />
            Delivery distance (km)
          </label>
          <input
            id="delivery-distance"
            placeholder="e.g. 1.5"
            type="number"
            inputMode="decimal"
            min="0"
            step="0.01"
            value={distance}
            onChange={(event) => changeDistance(event.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="delivery-address">
            <MapPin aria-hidden="true" />
            Delivery address
          </label>
          <input
            id="delivery-address"
            placeholder="Street and number"
            aria-describedby="address-hint"
            type="text"
            value={address}
            onChange={(event) => setAddress(event.target.value)}
          />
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
        <button type="submit" disabled={busy}>
          <Search aria-hidden="true" /> Search
        </button>
        <p id="address-hint" className="hint">
          Search by distance. Add the address before reserving or starting a use.
        </p>
      </form>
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
