import { useEffect, useState } from 'react'
import { apiFetch, problemMessage, sendJson } from '../api/client'

// The page where a technician closes the maintenance tickets they can close (HE-203). The tickets come
// from GET /api/v1/maintenance-tickets, which for a technician lists the unresolved tickets that have no
// technician or are assigned to them. Closing is PATCH /api/v1/maintenance-tickets/{id} with
// {status: 'RESOLVED', damage}; the backend checks the rules again and records the damage (BR11).

const TICKETS = '/api/v1/maintenance-tickets'
const TICKETS_FAILED = 'The tickets could not be read. Try again.'
const CLOSE_FAILED = 'The ticket could not be closed. Try again.'
const NO_TICKETS = 'There are no tickets you can close.'

const REASONS = { LOW_BATTERY: 'Low battery', FAULT: 'Fault', OPERATOR_REPORT: 'Operator report' }
const STATUSES = { OPEN: 'Open', ASSIGNED: 'Assigned', RESOLVED: 'Resolved' }
const DAMAGES = [
  { value: 'NONE', label: 'No damage' },
  { value: 'NEGLIGENCE', label: 'Damaged by negligence' },
  { value: 'MISSING', label: 'Missing' },
]

function TicketRow({ ticket, damage, busy, onDamage, onClose }) {
  const resolved = ticket.status === 'RESOLVED'

  return (
    <tr data-testid={`ticket-${ticket.id}`}>
      <th scope="row">{ticket.id}</th>
      <td>{ticket.scooterCode}</td>
      <td>{REASONS[ticket.reason] ?? ticket.reason}</td>
      <td>{STATUSES[ticket.status] ?? ticket.status}</td>
      <td>
        <div className="actions">
          <select
            aria-label={`Damage of ticket ${ticket.id}`}
            value={damage}
            disabled={busy || resolved}
            onChange={(event) => onDamage(ticket.id, event.target.value)}
            data-testid={`ticket-${ticket.id}-damage`}
          >
            {DAMAGES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
          <button
            type="button"
            disabled={busy || resolved}
            onClick={() => onClose(ticket)}
            data-testid={`ticket-${ticket.id}-close`}
          >
            {`Close ticket ${ticket.id}`}
          </button>
        </div>
      </td>
    </tr>
  )
}

export default function TechnicianTicketsPage({ title }) {
  const [tickets, setTickets] = useState([])
  const [loading, setLoading] = useState(true)
  const [message, setMessage] = useState(null)
  const [notice, setNotice] = useState(null)
  // The damage the technician picked for each ticket, by ticket id, until the ticket is closed.
  const [damages, setDamages] = useState({})
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch(TICKETS)
        if (!current) {
          return
        }
        if (response.ok) {
          setTickets(await response.json())
        } else {
          setMessage(await problemMessage(response, TICKETS_FAILED))
        }
      } catch {
        if (current) {
          setMessage(TICKETS_FAILED)
        }
      } finally {
        if (current) {
          setLoading(false)
        }
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])

  function chooseDamage(ticketId, damage) {
    setDamages((previous) => ({ ...previous, [ticketId]: damage }))
  }

  /** Closes the ticket with the damage the technician picked; a refusal is shown and the ticket kept. */
  async function close(ticket) {
    const damage = damages[ticket.id] ?? 'NONE'
    setBusy(true)
    setMessage(null)
    setNotice(null)
    try {
      const response = await sendJson(`${TICKETS}/${ticket.id}`, 'PATCH', { status: 'RESOLVED', damage })
      if (response.ok) {
        const changed = await response.json()
        setTickets((list) => list.map((item) => (item.id === changed.id ? changed : item)))
        setNotice(`Ticket ${changed.id} is closed.`)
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
    <section>
      <h2>{title}</h2>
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
      {!loading && !message && tickets.length === 0 && <p>{NO_TICKETS}</p>}
      {tickets.length > 0 && (
        <table>
          <thead>
            <tr>
              <th scope="col">Ticket</th>
              <th scope="col">Scooter</th>
              <th scope="col">Reason</th>
              <th scope="col">Status</th>
              <th scope="col">Close</th>
            </tr>
          </thead>
          <tbody>
            {tickets.map((ticket) => (
              <TicketRow
                key={ticket.id}
                ticket={ticket}
                damage={damages[ticket.id] ?? 'NONE'}
                busy={busy}
                onDamage={chooseDamage}
                onClose={close}
              />
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}
