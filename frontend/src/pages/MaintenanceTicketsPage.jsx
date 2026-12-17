import { useEffect, useState } from 'react'
import { UserRoundPlus } from 'lucide-react'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import { PageHeader, TableRegion } from '../components/UI'
import './MaintenanceTicketsPage.css'

// The operator assigns each maintenance ticket to an active technician (HE-202). The tickets come from
// GET /api/v1/maintenance-tickets, the technicians from GET /api/v1/technicians, and an assignment is
// PATCH /api/v1/maintenance-tickets/{id} with {technicianId}. The backend checks the rules again.

const TICKETS = '/api/v1/maintenance-tickets'
const TECHNICIANS = '/api/v1/technicians'
const TICKETS_FAILED = 'The tickets could not be read. Try again.'
const TECHNICIANS_FAILED = 'The technicians could not be read. Try again.'
const ASSIGN_FAILED = 'The ticket could not be assigned. Try again.'
const NO_TICKETS = 'There are no maintenance tickets.'
const NO_TECHNICIANS = 'There are no active technicians to assign.'
const RESOLVED = 'A resolved ticket cannot be reassigned.'

const REASONS = {
  LOW_BATTERY: 'Low battery',
  FAULT: 'Fault',
  OPERATOR_REPORT: 'Operator report',
  COURIER_REPORT: 'Courier report',
}
const STATUSES = { OPEN: 'Open', ASSIGNED: 'Assigned', RESOLVED: 'Resolved' }
const STATUS_TONES = { OPEN: 'warning', ASSIGNED: 'info', RESOLVED: 'success' }

/** The technician as the operator sees them: the name, or the email when there is no name. */
function technicianLabel(technician) {
  return technician.name || technician.email
}

/** Reads a list: { list } when the answer is OK, { failed } with the message to show otherwise. */
async function readList(path, failure) {
  try {
    const response = await apiFetch(path)
    if (response.ok) {
      return { list: await response.json() }
    }
    return { failed: await problemMessage(response, failure) }
  } catch {
    return { failed: failure }
  }
}

/** The technician the select shows for a ticket: the one the operator chose, else the one assigned. */
function selectedFor(ticket, choices) {
  if (choices[ticket.id] !== undefined) {
    return choices[ticket.id]
  }
  return ticket.technicianId == null ? '' : String(ticket.technicianId)
}

function TicketRow({ ticket, technicians, selected, busy, onSelect, onAssign }) {
  const resolved = ticket.status === 'RESOLVED'
  const current = ticket.technicianId == null ? '' : String(ticket.technicianId)
  const known = technicians.some((technician) => String(technician.id) === selected)
  const canAssign = !busy && !resolved && selected !== '' && selected !== current
  const hintId = `ticket-${ticket.id}-hint`

  return (
    <tr data-testid={`ticket-${ticket.id}`}>
      <th scope="row">{ticket.id}</th>
      <td>
        <strong>{ticket.scooterCode}</strong>
      </td>
      <td>{REASONS[ticket.reason] ?? ticket.reason}</td>
      <td>
        <span className={`badge ${STATUS_TONES[ticket.status] ?? ''}`}>{STATUSES[ticket.status] ?? ticket.status}</span>
      </td>
      <td>
        <div className="actions">
          <select
            aria-label={`Technician for ticket ${ticket.id}`}
            value={selected}
            disabled={busy || resolved}
            onChange={(event) => onSelect(ticket.id, event.target.value)}
            data-testid={`ticket-${ticket.id}-technician`}
          >
            {ticket.status === 'OPEN' && (
              <option value="" disabled>
                Not assigned
              </option>
            )}
            {selected !== '' && !known && <option value={selected}>Technician no longer active</option>}
            {technicians.map((technician) => (
              <option key={technician.id} value={String(technician.id)}>
                {technicianLabel(technician)}
              </option>
            ))}
          </select>
          <button
            type="button"
            disabled={!canAssign}
            aria-describedby={resolved ? hintId : undefined}
            onClick={() => onAssign(ticket)}
            data-testid={`ticket-${ticket.id}-assign`}
          >
            <UserRoundPlus aria-hidden="true" />
            {`Assign ticket ${ticket.id}`}
          </button>
        </div>
        {resolved && (
          <p id={hintId} className="hint">
            {RESOLVED}
          </p>
        )}
      </td>
    </tr>
  )
}

export default function MaintenanceTicketsPage({ title }) {
  const [tickets, setTickets] = useState([])
  const [technicians, setTechnicians] = useState([])
  const [loading, setLoading] = useState(true)
  const [techniciansFailed, setTechniciansFailed] = useState(false)
  const [message, setMessage] = useState(null)
  const [notice, setNotice] = useState(null)
  // The technician the operator picked for each ticket, by ticket id, until the ticket is assigned.
  const [choices, setChoices] = useState({})
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let current = true
    async function load() {
      const [ticketsResult, techniciansResult] = await Promise.all([
        readList(TICKETS, TICKETS_FAILED),
        readList(TECHNICIANS, TECHNICIANS_FAILED),
      ])
      if (current) {
        setTickets(ticketsResult.list ?? [])
        setTechnicians(techniciansResult.list ?? [])
        setTechniciansFailed(Boolean(techniciansResult.failed))
        setMessage(ticketsResult.failed ?? techniciansResult.failed ?? null)
        setLoading(false)
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])

  function choose(ticketId, technicianId) {
    setChoices((previous) => ({ ...previous, [ticketId]: technicianId }))
  }

  /** Assigns the ticket to the technician the operator picked; a refusal is shown and the ticket kept. */
  async function assign(ticket) {
    const technicianId = Number(selectedFor(ticket, choices))
    const chosen = technicians.find((technician) => technician.id === technicianId)
    setBusy(true)
    setMessage(null)
    setNotice(null)
    try {
      const response = await sendJson(`${TICKETS}/${ticket.id}`, 'PATCH', { technicianId })
      if (response.ok) {
        const changed = await response.json()
        setTickets((list) => list.map((item) => (item.id === changed.id ? changed : item)))
        setNotice(`Ticket ${changed.id} is assigned to ${chosen ? technicianLabel(chosen) : 'the technician'}.`)
      } else {
        setMessage(await problemMessage(response, ASSIGN_FAILED))
      }
    } catch {
      setMessage(ASSIGN_FAILED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <PageHeader title={title} description="Review repair requests and assign technicians to scooters." />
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
      {!loading && !message && tickets.length === 0 && <p className="panel">{NO_TICKETS}</p>}
      {!loading && !techniciansFailed && technicians.length === 0 && <p className="panel">{NO_TECHNICIANS}</p>}
      {tickets.length > 0 && (
        <TableRegion label={title}>
          <table className="maintenance-table">
            <thead>
              <tr>
                <th scope="col">Ticket</th>
                <th scope="col">Scooter</th>
                <th scope="col">Reason</th>
                <th scope="col">Status</th>
                <th scope="col">Technician</th>
              </tr>
            </thead>
            <tbody>
              {tickets.map((ticket) => (
                <TicketRow
                  key={ticket.id}
                  ticket={ticket}
                  technicians={technicians}
                  selected={selectedFor(ticket, choices)}
                  busy={busy}
                  onSelect={choose}
                  onAssign={assign}
                />
              ))}
            </tbody>
          </table>
        </TableRegion>
      )}
    </section>
  )
}
