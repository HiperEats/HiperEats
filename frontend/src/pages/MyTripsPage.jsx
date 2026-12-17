import { useEffect, useId, useState } from 'react'
import { Scooter, Store } from 'lucide-react'
import { PageHeader } from '../components/UI'
import { apiFetch } from '../api/client'
import './MyTripsPage.css'

const BOOKINGS = '/api/v1/bookings'
const LOAD_FAILED = 'Your trips could not be loaded. Try again.'
const NONE_YET = 'You have no uses yet.'
/** Shown in place of a value that does not exist yet, for a use in progress. */
const NO_VALUE = '-'

/** Times of the platform, Europe/Lisbon, whatever the zone of the browser. */
const LISBON_DATE_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

function lisbonDateTime(isoDateTime) {
  return LISBON_DATE_TIME.format(new Date(isoDateTime))
}

/** "€2.00": the overtime charged to the chain, in euros (BR7). */
function euros(amount) {
  return `€${Number(amount).toFixed(2)}`
}

/** "12.5 km": the distance of a use, with one decimal. */
function kilometres(distance) {
  return `${Number(distance).toFixed(1)} km`
}

/** One use of the courier: its scooter and store, its times, duration, distance and overtime (HE-39). */
function Trip({ trip }) {
  const inProgress = trip.state === 'IN_PROGRESS'
  return (
    <li className="panel trip" data-state={trip.state}>
      <div className="trip-header">
        <span className="trip-scooter" data-testid="trip-scooter">
          <Scooter aria-hidden="true" />
          {trip.scooterCode}
        </span>
        <span className="trip-store" data-testid="trip-store">
          <Store aria-hidden="true" />
          {trip.storeName}
        </span>
        {inProgress && <span className="badge success">In progress</span>}
      </div>
      <dl className="trip-details">
        <div>
          <dt>Start</dt>
          <dd data-testid="trip-start">{lisbonDateTime(trip.startedAt)}</dd>
        </div>
        <div>
          <dt>End</dt>
          <dd data-testid="trip-end">{trip.endedAt ? lisbonDateTime(trip.endedAt) : NO_VALUE}</dd>
        </div>
        <div>
          <dt>Duration</dt>
          <dd data-testid="trip-duration">{`${trip.durationMinutes} min`}</dd>
        </div>
        <div>
          <dt>Distance</dt>
          <dd data-testid="trip-distance">{trip.distanceKm === null ? NO_VALUE : kilometres(trip.distanceKm)}</dd>
        </div>
        <div>
          <dt>Overtime to the chain</dt>
          <dd data-testid="trip-overtime">{trip.overtimeCharge === null ? NO_VALUE : euros(trip.overtimeCharge)}</dd>
        </div>
      </dl>
    </li>
  )
}

/**
 * The courier's uses (HE-39): the one in progress first, then the past ones from the newest to the
 * oldest, as the API sends them. Each shows its scooter, store, start and end (Lisbon time), duration,
 * distance and the overtime charged to the chain (BR7, BR10). The API only returns the courier's own
 * uses; the backend checks the role on every call.
 */
export default function MyTripsPage({ title }) {
  const titleId = useId()
  const [trips, setTrips] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch(BOOKINGS)
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setTrips(list)
          setError(null)
        }
      } catch {
        if (current) {
          setError(LOAD_FAILED)
        }
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])

  return (
    <section className="my-trips">
      <PageHeader
        id={titleId}
        title={title}
        description="Your current and past scooter trips. Times are shown in Lisbon time."
      />
      {error && (
        <p role="alert" className="error" data-testid="trips-error">
          {error}
        </p>
      )}
      {trips === null && !error && <p>Loading your trips…</p>}
      {trips?.length === 0 && <p className="panel hint">{NONE_YET}</p>}
      {trips?.length > 0 && (
        <ol className="trips" aria-labelledby={titleId}>
          {trips.map((trip) => (
            <Trip key={trip.id} trip={trip} />
          ))}
        </ol>
      )}
    </section>
  )
}
