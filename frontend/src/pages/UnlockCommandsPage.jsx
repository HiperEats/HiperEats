import { useEffect, useId, useState } from 'react'
import { apiFetch } from '../api/client'
import './TicketsPage.css'

const LOAD_FAILED = 'The unlock commands could not be loaded. Try again.'

/** How long after a read the open page reads the list again: a command gives up 30 s after it is sent. */
const REFRESH_MS = 15_000

const FIRST_SENT = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

/** "14 Dec, 19:40:00": when the command was first sent, in Europe/Lisbon, whatever the zone of the browser. */
function firstSent(firstSentAt) {
  return FIRST_SENT.format(new Date(firstSentAt))
}

/**
 * The scooters whose unlock command got no acknowledgement after its last attempt, for operators and
 * technicians (HE-63, BR12): the longest waiting first. A command acknowledged later leaves the list.
 */
export default function UnlockCommandsPage({ title }) {
  const titleId = useId()
  const [unlocks, setUnlocks] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    let refresh
    async function load() {
      try {
        const response = await apiFetch('/api/v1/scooters?unlockPending=true')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setUnlocks(list)
          setError(null)
        }
      } catch {
        if (current) {
          setError(LOAD_FAILED)
        }
      } finally {
        // Only after this read ends, so that a slow one never replaces the answer of a newer one.
        if (current) {
          refresh = setTimeout(load, REFRESH_MS)
        }
      }
    }
    void load()
    return () => {
      current = false
      clearTimeout(refresh)
    }
  }, [])

  return (
    <section className="tickets-page">
      <h2 id={titleId}>{title}</h2>
      {error && (
        <p role="alert" className="error" data-testid="unlocks-error">
          {error}
        </p>
      )}
      {unlocks === null && !error && <p>Loading the unlock commands…</p>}
      {unlocks?.length === 0 && <p>Every unlock command was acknowledged.</p>}
      {unlocks?.length > 0 && (
        <ol className="tickets" aria-labelledby={titleId}>
          {unlocks.map((unlock) => (
            <li key={unlock.scooterCode} className="ticket panel">
              <div className="ticket-header">
                <span className="ticket-scooter" data-testid="unlock-scooter">
                  {unlock.scooterCode}
                </span>
                <span className="ticket-due" data-testid="unlock-first-sent">
                  First sent <time dateTime={unlock.firstSentAt}>{firstSent(unlock.firstSentAt)}</time>
                </span>
              </div>
              <dl className="ticket-details">
                <div>
                  <dt>Store</dt>
                  <dd>{unlock.storeName}</dd>
                </div>
              </dl>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}
