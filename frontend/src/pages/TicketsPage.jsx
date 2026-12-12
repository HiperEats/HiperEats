import { useEffect, useId, useState } from 'react'
import { apiFetch } from '../api/client'
import { dueTime, reasonText } from '../tickets'
import './TicketsPage.css'

const LOAD_FAILED = 'The tickets could not be loaded. Try again.'

/** How long after a read the open page reads the tickets again: the marks change with time (BR16). */
const REFRESH_MS = 60_000

/** The tickets that are marked (BR16); one that is on time has no mark. */
const MARKS = {
  AT_RISK: { text: 'At risk', className: 'ticket-at-risk' },
  BREACHED: { text: 'SLA breached', className: 'ticket-breached' },
}

function Ticket({ ticket }) {
  const mark = MARKS[ticket.slaStatus]
  return (
    <li className={mark ? `ticket ${mark.className}` : 'ticket'}>
      <div className="ticket-header">
        <span className="ticket-scooter" data-testid="ticket-scooter">
          {ticket.scooterCode}
        </span>
        {mark && (
          <span className="ticket-mark" data-testid="ticket-mark">
            {mark.text}
          </span>
        )}
        <span className="ticket-due" data-testid="ticket-due">
          Due <time dateTime={ticket.dueAt}>{dueTime(ticket.dueAt)}</time>
        </span>
      </div>
      <dl className="ticket-details">
        <div>
          <dt>Store</dt>
          <dd>{ticket.storeName}</dd>
        </div>
        <div>
          <dt>Reason</dt>
          <dd data-testid="ticket-reason">{reasonText(ticket)}</dd>
        </div>
        <div>
          <dt>Technician</dt>
          <dd>{ticket.technicianName ?? 'Not assigned'}</dd>
        </div>
      </dl>
    </li>
  )
}

/**
 * The open tickets of every store, for operators and technicians (HE-62): the earliest SLA deadline
 * first (BR9), with the ones at risk or breached marked (BR16). The backend orders and marks them.
 */
export default function TicketsPage({ title }) {
  const titleId = useId()
  const [tickets, setTickets] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    let refresh
    async function load() {
      try {
        const response = await apiFetch('/api/v1/maintenance-tickets')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setTickets(list)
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
        <p role="alert" className="error" data-testid="tickets-error">
          {error}
        </p>
      )}
      {tickets === null && !error && <p>Loading the tickets…</p>}
      {tickets?.length === 0 && <p>There are no open tickets.</p>}
      {tickets?.length > 0 && (
        <ol className="tickets" aria-labelledby={titleId}>
          {tickets.map((ticket) => (
            <Ticket key={ticket.id} ticket={ticket} />
          ))}
        </ol>
      )}
    </section>
  )
}
