import { useEffect, useRef, useState } from 'react'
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

const TYPE_NAMES = { STANDARD: 'Standard', LONG_RANGE: 'Long range' }

/** The colour of the battery bar: low below 30 %, medium below 60 %. Only a visual hint. */
function batteryLevel(percent) {
  if (percent < 30) {
    return 'low'
  }
  return percent < 60 ? 'medium' : 'high'
}

function ScooterCard({ scooter, onStart, starting }) {
  return (
    <li className="scooter-card">
      <div className="scooter-main">
        <span className="scooter-code" data-testid="scooter-code">
          {scooter.code}
        </span>
        <span className={`scooter-type scooter-type-${scooter.type.toLowerCase()}`}>{TYPE_NAMES[scooter.type]}</span>
      </div>
      <div className="scooter-battery">
        <span className="battery-bar" aria-hidden="true">
          <span
            className={`battery-fill battery-${batteryLevel(scooter.batteryPercent)}`}
            style={{ width: `${scooter.batteryPercent}%` }}
          />
        </span>
        <span className="battery-percent">{`${scooter.batteryPercent}%`}</span>
      </div>
      <button
        type="button"
        className="start-use"
        disabled={starting}
        aria-label={`Start use of ${scooter.code}`}
        onClick={() => onStart(scooter.code)}
      >
        Start use
      </button>
    </li>
  )
}

/**
 * The scooters a courier can take for a delivery (HE-183, API of HE-31): the courier gives the
 * distance of the delivery, the API answers with the available scooters of the courier's own store
 * that have the range for it (BR1) and are of a type that serves that distance (BR14). The courier
 * can then narrow the list by type, on the page, and start a use of one of them for the delivery
 * (HE-32): the platform unlocks it (BR12), or says which rule refuses it.
 */
export default function AvailableScootersPage({ title }) {
  const [distance, setDistance] = useState('')
  const [type, setType] = useState('')
  const [scooters, setScooters] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const [address, setAddress] = useState('')
  /** The distance of the list shown, sent when a use starts. */
  const [searchedKm, setSearchedKm] = useState(null)
  const [starting, setStarting] = useState(false)
  const [started, setStarted] = useState(null)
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

  async function startUse(code) {
    if (address.trim() === '') {
      setError(ADDRESS_REQUIRED)
      return
    }
    setError(null)
    setStarting(true)
    try {
      const response = await sendJson('/api/v1/bookings', 'POST', {
        scooterCode: code,
        deliveryAddress: address.trim(),
        deliveryDistanceKm: searchedKm,
      })
      if (response.status === 401) {
        return
      }
      if (!response.ok) {
        setError(await problemMessage(response, START_FAILED))
        return
      }
      const use = await response.json()
      setStarted(use)
      setAddress('')
      setScooters(null)
    } catch {
      setError(START_FAILED)
    } finally {
      setStarting(false)
    }
  }

  const shown = scooters === null ? [] : scooters.filter((scooter) => type === '' || scooter.type === type)

  return (
    <section className="available-scooters">
      <h2>{title}</h2>
      <form className="scooter-search" onSubmit={search} noValidate>
        <div className="field">
          <label htmlFor="delivery-distance">Delivery distance (km)</label>
          <input
            id="delivery-distance"
            type="number"
            inputMode="decimal"
            min="0"
            step="0.01"
            value={distance}
            onChange={(event) => changeDistance(event.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="delivery-address">Delivery address</label>
          <input
            id="delivery-address"
            className="delivery-address"
            type="text"
            value={address}
            onChange={(event) => setAddress(event.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="scooter-type">Type</label>
          <select id="scooter-type" value={type} onChange={(event) => setType(event.target.value)}>
            <option value="">All</option>
            <option value="STANDARD">Standard</option>
            <option value="LONG_RANGE">Long range</option>
          </select>
        </div>
        <button type="submit" disabled={busy}>
          Search
        </button>
      </form>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {started && (
        <p role="status" className="use-started" data-testid="use-started">
          {`Use of ${started.scooterCode} started: the scooter is unlocked.`}
        </p>
      )}
      {scooters !== null && scooters.length === 0 && (
        <p className="scooters-empty">No scooter is available for this delivery.</p>
      )}
      {scooters !== null && scooters.length > 0 && shown.length === 0 && (
        <p className="scooters-empty">No scooter of this type is available for this delivery.</p>
      )}
      {shown.length > 0 && (
        <ul aria-label="Available scooters" className="scooter-list">
          {shown.map((scooter) => (
            <ScooterCard key={scooter.code} scooter={scooter} onStart={startUse} starting={starting} />
          ))}
        </ul>
      )}
    </section>
  )
}
