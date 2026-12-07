import { useEffect, useRef, useState } from 'react'
import { apiFetch } from '../api/client'
import './AvailableScootersPage.css'

const LOAD_FAILED = 'The scooters could not be loaded. Try again.'
const INVALID_DISTANCE = 'Enter a delivery distance greater than 0 km.'

const TYPE_NAMES = { STANDARD: 'Standard', LONG_RANGE: 'Long range' }

/** The colour of the battery bar: low below 30 %, medium below 60 %. Only a visual hint. */
function batteryLevel(percent) {
  if (percent < 30) {
    return 'low'
  }
  return percent < 60 ? 'medium' : 'high'
}

function ScooterCard({ scooter }) {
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
    </li>
  )
}

/**
 * The scooters a courier can take for a delivery (HE-183, API of HE-31): the courier gives the
 * distance of the delivery, the API answers with the available scooters of the courier's own store
 * that have the range for it (BR1) and are of a type that serves that distance (BR14). The courier
 * can then narrow the list by type, on the page.
 */
export default function AvailableScootersPage({ title }) {
  const [distance, setDistance] = useState('')
  const [type, setType] = useState('')
  const [scooters, setScooters] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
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
    const searchNumber = lastSearch.current + 1
    lastSearch.current = searchNumber
    setError(null)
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
            step="0.1"
            value={distance}
            onChange={(event) => setDistance(event.target.value)}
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
      {scooters !== null && scooters.length === 0 && (
        <p className="scooters-empty">No scooter is available for this delivery.</p>
      )}
      {scooters !== null && scooters.length > 0 && shown.length === 0 && (
        <p className="scooters-empty">No scooter of this type is available for this delivery.</p>
      )}
      {shown.length > 0 && (
        <ul aria-label="Available scooters" className="scooter-list">
          {shown.map((scooter) => (
            <ScooterCard key={scooter.code} scooter={scooter} />
          ))}
        </ul>
      )}
    </section>
  )
}
