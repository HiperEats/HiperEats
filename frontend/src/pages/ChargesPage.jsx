import { useEffect, useId, useState } from 'react'
import { apiFetch } from '../api/client'
import './ChargesPage.css'

const LOAD_FAILED = 'The charges could not be loaded. Try again.'
const NONE_YET = 'There are no charges to the chain yet.'

const LISBON_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

const TYPE_NAMES = { OVERTIME: 'Overtime' }
const STATUS_NAMES = { PENDING: 'Pending', PAID: 'Paid', FAILED: 'Failed' }

/** "€4.00": the amount of a charge, in euros (BR7). */
function euros(amount) {
  return `€${Number(amount).toFixed(2)}`
}

function Charge({ charge }) {
  return (
    <li className="charge">
      <div className="charge-header">
        <span className="charge-amount" data-testid="charge-amount">
          {euros(charge.amount)}
        </span>
        <span className={`charge-status charge-status-${charge.status.toLowerCase()}`} data-testid="charge-status">
          {STATUS_NAMES[charge.status] ?? charge.status}
        </span>
      </div>
      <dl className="charge-details">
        <div>
          <dt>Type</dt>
          <dd data-testid="charge-type">{TYPE_NAMES[charge.type] ?? charge.type}</dd>
        </div>
        <div>
          <dt>Scooter</dt>
          <dd data-testid="charge-scooter">{charge.scooterCode}</dd>
        </div>
        <div>
          <dt>Store</dt>
          <dd data-testid="charge-store">{charge.storeName}</dd>
        </div>
        <div>
          <dt>Date</dt>
          <dd>
            <time dateTime={charge.createdAt} data-testid="charge-date">
              {LISBON_TIME.format(new Date(charge.createdAt))}
            </time>
          </dd>
        </div>
      </dl>
    </li>
  )
}

/**
 * The charges to the hypermarket chain (HE-206, US26): the type, amount, status, scooter, store and
 * date of each one, the most recent first, as the API sends them. Only the chain manager and the
 * admin open it; the backend checks the role on every call.
 */
export default function ChargesPage({ title }) {
  const titleId = useId()
  const [charges, setCharges] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/charges')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setCharges(list)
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
    <section className="charges-page">
      <h2 id={titleId}>{title}</h2>
      {error && (
        <p role="alert" className="error" data-testid="charges-error">
          {error}
        </p>
      )}
      {charges === null && !error && <p>Loading the charges…</p>}
      {charges?.length === 0 && <p>{NONE_YET}</p>}
      {charges?.length > 0 && (
        <ol className="charges" aria-labelledby={titleId}>
          {charges.map((charge) => (
            <Charge key={charge.id} charge={charge} />
          ))}
        </ol>
      )}
    </section>
  )
}
