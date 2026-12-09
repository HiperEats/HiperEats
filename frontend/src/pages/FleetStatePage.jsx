import { useEffect, useId, useState } from 'react'
import { apiFetch } from '../api/client'
import './FleetStatePage.css'

const LOAD_FAILED = 'The fleet state could not be loaded. Try again.'

/** The states counted on the dashboard, in the order a scooter goes through them; retired ones are left out. */
const STATES = [
  ['AVAILABLE', 'Available'],
  ['RESERVED', 'Reserved'],
  ['IN_USE', 'In use'],
  ['MAINTENANCE', 'Maintenance'],
  ['INACTIVE', 'Inactive'],
]

/** Shorter labels for the narrow boxes of a phone; the full name stays for screen readers. */
const SHORT_NAMES = { MAINTENANCE: 'Maint.' }

const TYPE_NAMES = { STANDARD: 'Standard', LONG_RANGE: 'Long range' }
const STATE_NAMES = Object.fromEntries(STATES)

function ScooterList({ label, scooters, empty, low = false }) {
  const id = useId()
  return (
    <div className="fleet-list">
      <h4 id={id}>{label}</h4>
      {scooters.length === 0 ? (
        <p className="fleet-empty">{empty}</p>
      ) : (
        <ul aria-labelledby={id}>
          {scooters.map((scooter) => (
            <li key={scooter.code}>
              <span className="fleet-code" data-testid="scooter-code">
                {scooter.code}
              </span>
              <span className="fleet-meta">
                {TYPE_NAMES[scooter.type] ?? scooter.type}
                {low && ` · ${STATE_NAMES[scooter.state] ?? scooter.state}`}
              </span>
              <span className={low ? 'fleet-battery fleet-battery-low' : 'fleet-battery'} data-testid="battery">
                {scooter.batteryPercent == null ? '—' : `${scooter.batteryPercent}%`}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function StoreCard({ store }) {
  const id = useId()
  const total = STATES.reduce((sum, [state]) => sum + (store.scootersByState[state] ?? 0), 0)
  return (
    <section className="fleet-store" aria-labelledby={id}>
      <div className="fleet-store-header">
        <h3 id={id}>{store.storeName}</h3>
        <span className="fleet-total" data-testid="store-total">
          {total === 1 ? '1 scooter' : `${total} scooters`}
        </span>
      </div>
      <dl className="fleet-counts">
        {STATES.map(([state, name]) => {
          const count = store.scootersByState[state] ?? 0
          const classes = `fleet-count fleet-count-${state.toLowerCase()}${count === 0 ? ' fleet-count-zero' : ''}`
          return (
            <div key={state} className={classes}>
              <dt>
                {SHORT_NAMES[state] ? (
                  <>
                    <span className="fleet-label-full">{name}</span>
                    <span className="fleet-label-short" aria-hidden="true">
                      {SHORT_NAMES[state]}
                    </span>
                  </>
                ) : (
                  name
                )}
              </dt>
              <dd data-testid={`count-${state}`}>{count}</dd>
            </div>
          )
        })}
      </dl>
      <div className="fleet-lists">
        <ScooterList label="In maintenance" scooters={store.inMaintenance} empty="No scooter in maintenance." />
        <ScooterList label="Low battery" scooters={store.lowBattery} empty="No scooter with low battery." low />
      </div>
    </section>
  )
}

/**
 * The fleet state of every store, for operators and technicians (HE-61): how many scooters are in each
 * state, and the scooters in maintenance or at or below the low-battery alert level (BR8, applied by
 * the backend).
 */
export default function FleetStatePage({ title }) {
  const [stores, setStores] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/stores/fleet-state')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setStores(list)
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
    <section className="fleet-page">
      <h2>{title}</h2>
      {error && (
        <p role="alert" className="error" data-testid="fleet-error">
          {error}
        </p>
      )}
      {stores === null && !error && <p>Loading the fleet state…</p>}
      {stores?.length === 0 && <p>There are no stores yet.</p>}
      {stores?.map((store) => (
        <StoreCard key={store.storeId} store={store} />
      ))}
    </section>
  )
}
