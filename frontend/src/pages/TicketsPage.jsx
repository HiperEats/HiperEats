import { useEffect, useId, useState } from 'react'
import { CircleCheckBig, Clock3, Scooter } from 'lucide-react'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import { PageHeader } from '../components/UI'
import { dueTime, reasonText } from '../tickets'
import './TicketsPage.css'

const TICKETS = '/api/v1/maintenance-tickets'
const LOAD_FAILED = 'The tickets could not be loaded. Try again.'
const CLOSE_FAILED = 'The ticket could not be closed. Try again.'

/** How long after a read the open page reads the tickets again: the marks change with time (BR16). */
const REFRESH_MS = 60_000

/** The tickets that are marked (BR16); one that is on time has no mark. */
const MARKS = {
  AT_RISK: { text: 'At risk', className: 'warning' },
  BREACHED: { text: 'SLA breached', className: 'danger' },
}

/** What the technician records about a scooter when closing its ticket (BR11). */
const DAMAGES = [
  { value: 'NONE', label: 'No damage' },
  { value: 'NEGLIGENCE', label: 'Damaged by negligence' },
  { value: 'MISSING', label: 'Missing' },
]

/** "€600.00": the amounts are in euros with 2 decimals, as on the charges page. */
function euros(amount) {
  return `€${Number(amount).toFixed(2)}`
}

/**
 * What the closing says (HE-203): the ticket is closed; its damage charge (BR11) is paid or refused, as Stripe
 * answered; a missing scooter is inactive until an operator reactivates it or retires it (HE-205).
 */
function closingNotice(ticket, damage, closed) {
  const parts = [`Ticket ${ticket.id} is closed.`]
  if (closed.damageCharge) {
    const charge = `The damage charge of ${euros(closed.damageCharge.amount)} to the chain`
    parts.push(closed.damageCharge.status === 'PAID' ? `${charge} was paid.` : `${charge} was refused.`)
  }
  if (damage === 'MISSING') {
    parts.push(
      `Scooter ${ticket.scooterCode} is inactive until an operator reactivates it, if it is found, or retires it.`,
    )
  }
  return parts.join(' ')
}

function Ticket({ ticket, damage, busy, confirming, onDamage, onClose, onConfirm, onCancel }) {
  const mark = MARKS[ticket.slaStatus]
  return (
    <li className="ticket panel" data-sla={ticket.slaStatus}>
      <div className="ticket-header">
        <span className="ticket-scooter" data-testid="ticket-scooter">
          <Scooter aria-hidden="true" />
          {ticket.scooterCode}
        </span>
        {mark && (
          <span className={`badge ${mark.className}`} data-testid="ticket-mark">
            {mark.text}
          </span>
        )}
        <span className="ticket-due" data-testid="ticket-due">
          <Clock3 aria-hidden="true" />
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
      {ticket.closable && (
        <div className="ticket-close">
          <select
            aria-label={`Damage of ticket ${ticket.id}`}
            value={damage}
            disabled={busy || confirming}
            onChange={(event) => onDamage(ticket.id, event.target.value)}
            data-testid={`ticket-${ticket.id}-damage`}
          >
            {DAMAGES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
          {confirming ? (
            <div className="ticket-confirm" data-testid={`ticket-${ticket.id}-confirm`}>
              <p>{`The chain is charged ${euros(ticket.chargeIfDamaged)} for the scooter.`}</p>
              <button type="button" disabled={busy} onClick={() => onConfirm(ticket)}>
                {`Confirm closing ticket ${ticket.id}`}
              </button>
              <button type="button" disabled={busy} onClick={onCancel}>
                {`Cancel closing ticket ${ticket.id}`}
              </button>
            </div>
          ) : (
            <button
              type="button"
              disabled={busy}
              onClick={() => onClose(ticket)}
              data-testid={`ticket-${ticket.id}-close`}
            >
              <CircleCheckBig aria-hidden="true" />
              {`Close ticket ${ticket.id}`}
            </button>
          )}
        </div>
      )}
    </li>
  )
}

/**
 * The open tickets of every store, for operators and technicians (HE-62): the earliest SLA deadline
 * first (BR9), with the ones at risk or breached marked (BR16). The tickets the caller can close (HE-203)
 * have the damage picker and the close button; the backend says which those are.
 */
export default function TicketsPage({ title }) {
  const titleId = useId()
  const [tickets, setTickets] = useState(null)
  const [error, setError] = useState(null)
  // The damage picked for each ticket, by ticket id, until the ticket is closed (BR11).
  const [damages, setDamages] = useState({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState(null)
  const [notice, setNotice] = useState(null)
  // The ticket, by id, whose closing with a damage waits for the technician to confirm the charge (BR11).
  const [confirming, setConfirming] = useState(null)

  useEffect(() => {
    let current = true
    let refresh
    async function load() {
      try {
        const response = await apiFetch(TICKETS)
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

  function chooseDamage(ticketId, damage) {
    setDamages((previous) => ({ ...previous, [ticketId]: damage }))
  }

  /** A damage is charged to the chain (BR11), so a closing with one waits for the technician to confirm it. */
  function askToClose(ticket) {
    const damage = damages[ticket.id] ?? 'NONE'
    if (damage === 'NONE') {
      void close(ticket)
    } else {
      setConfirming(ticket.id)
    }
  }

  /** Closes the ticket with the damage picked: a closed ticket leaves the list and says what it charged; a refusal is shown and the ticket kept. */
  async function close(ticket) {
    const damage = damages[ticket.id] ?? 'NONE'
    setBusy(true)
    setMessage(null)
    setNotice(null)
    setConfirming(null)
    try {
      const response = await sendJson(`${TICKETS}/${ticket.id}`, 'PATCH', { status: 'RESOLVED', damage })
      if (response.ok) {
        const closed = await response.json().catch(() => ({}))
        setTickets((list) => list.filter((item) => item.id !== ticket.id))
        setNotice(closingNotice(ticket, damage, closed))
      } else {
        setMessage(await problemMessage(response, CLOSE_FAILED))
      }
    } catch {
      setMessage(CLOSE_FAILED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="tickets-page">
      <PageHeader
        id={titleId}
        title={title}
        description="Open maintenance tickets, with the earliest deadlines first."
      />
      {error && (
        <p role="alert" className="error" data-testid="tickets-error">
          {error}
        </p>
      )}
      {message && (
        <p role="alert" className="error" data-testid="tickets-message">
          {message}
        </p>
      )}
      {notice && (
        <p role="status" className="notice" data-testid="tickets-notice">
          {notice}
        </p>
      )}
      {tickets === null && !error && <p>Loading the tickets…</p>}
      {tickets?.length === 0 && <p className="panel">There are no open tickets.</p>}
      {tickets?.length > 0 && (
        <ol className="tickets" aria-labelledby={titleId}>
          {tickets.map((ticket) => (
            <Ticket
              key={ticket.id}
              ticket={ticket}
              damage={damages[ticket.id] ?? 'NONE'}
              busy={busy}
              confirming={confirming === ticket.id}
              onDamage={chooseDamage}
              onClose={askToClose}
              onConfirm={close}
              onCancel={() => setConfirming(null)}
            />
          ))}
        </ol>
      )}
    </section>
  )
}
