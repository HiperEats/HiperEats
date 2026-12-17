import { useEffect, useState } from 'react'
import { CircleAlert, Clock3, ReceiptEuro } from 'lucide-react'
import { apiFetch, problemMessage } from '../api/client'
import { PageHeader, TableRegion } from '../components/UI'
import './ChargesPage.css'

// The charges to the hypermarket chain (HE-205, with the overtime charges of HE-204): the overtime of a use
// (BR7) and a scooter damaged by negligence or missing when its ticket was closed (BR11). They come from
// GET /api/v1/charges, the most recent first, for the chain manager and the admin. Nothing is ever charged
// to a courier. Each charge shows the scooter and the store it is for (HE-206).

const CHARGES = '/api/v1/charges'
const LOAD_FAILED = 'The charges could not be read. Try again.'
const NO_CHARGES = 'There are no charges to the chain.'
const BILLED_TO_CHAIN = 'Every charge is billed to the hypermarket chain, never to a courier.'

const TYPES = { OVERTIME: 'Overtime', DAMAGE: 'Damage' }
const STATUSES = { PENDING: 'Pending', PAID: 'Paid', FAILED: 'Failed' }
const STATUS_TONES = { PENDING: 'warning', PAID: 'success', FAILED: 'danger' }

/** When a charge was created, in Europe/Lisbon, whatever the zone of the browser. */
const LISBON_DATE_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** "€600.00": the amounts are in euros with 2 decimals. */
function euros(amount) {
  return `€${Number(amount).toFixed(2)}`
}

/** What the charge is for: the use of an overtime charge, the ticket of a damage charge. */
function subjectOf(charge) {
  if (charge.maintenanceTicketId != null) {
    return `Ticket ${charge.maintenanceTicketId}`
  }
  return `Use ${charge.bookingId}`
}

/** The total paid, and how many charges Stripe has not paid (FAILED) or not answered yet (PENDING). */
function summaryOf(charges) {
  const paid = charges
    .filter((charge) => charge.status === 'PAID')
    .reduce((total, charge) => total + Number(charge.amount), 0)
  const count = (status) => charges.filter((charge) => charge.status === status).length
  return { paid, failed: count('FAILED'), pending: count('PENDING') }
}

/** Reads the charges: { list } when the answer is OK, { failed } with the message to show otherwise. */
async function readCharges() {
  try {
    const response = await apiFetch(CHARGES)
    if (response.ok) {
      return { list: await response.json() }
    }
    return { failed: await problemMessage(response, LOAD_FAILED) }
  } catch {
    return { failed: LOAD_FAILED }
  }
}

function ChargeRow({ charge }) {
  return (
    <tr data-testid={`charge-${charge.id}`}>
      <th scope="row">{charge.id}</th>
      <td>{TYPES[charge.type] ?? charge.type}</td>
      <td>{subjectOf(charge)}</td>
      <td>{charge.scooterCode}</td>
      <td>{charge.storeName}</td>
      <td className="charge-amount">{euros(charge.amount)}</td>
      <td>
        <span className={`badge ${STATUS_TONES[charge.status] ?? ''}`}>{STATUSES[charge.status] ?? charge.status}</span>
      </td>
      <td>{LISBON_DATE_TIME.format(new Date(charge.createdAt))}</td>
    </tr>
  )
}

export default function ChargesPage({ title }) {
  const [charges, setCharges] = useState([])
  const [loading, setLoading] = useState(true)
  const [message, setMessage] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      const result = await readCharges()
      if (current) {
        setCharges(result.list ?? [])
        setMessage(result.failed ?? null)
        setLoading(false)
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])

  const summary = summaryOf(charges)

  return (
    <section className="charges-page">
      <PageHeader title={title} description={BILLED_TO_CHAIN} />
      {message && (
        <p role="alert" className="error" data-testid="charges-message">
          {message}
        </p>
      )}
      {!loading && !message && charges.length === 0 && <p className="panel">{NO_CHARGES}</p>}
      {charges.length > 0 && (
        <>
          <dl className="charges-summary" data-testid="charges-summary">
            <div className="panel charges-paid">
              <dt>
                <ReceiptEuro aria-hidden="true" />
                Paid:{' '}
              </dt>
              <dd>{euros(summary.paid)}</dd>
            </div>
            <div className="panel charges-failed">
              <dt>
                <CircleAlert aria-hidden="true" />
                Failed:{' '}
              </dt>
              <dd>{summary.failed}</dd>
            </div>
            <div className="panel charges-pending">
              <dt>
                <Clock3 aria-hidden="true" />
                Pending:{' '}
              </dt>
              <dd>{summary.pending}</dd>
            </div>
          </dl>
          <TableRegion label={title}>
            <table>
              <caption className="visually-hidden">Charges to the chain, the most recent first</caption>
              <thead>
                <tr>
                  <th scope="col">Charge</th>
                  <th scope="col">Type</th>
                  <th scope="col">For</th>
                  <th scope="col">Scooter</th>
                  <th scope="col">Store</th>
                  <th scope="col" className="charge-amount">
                    Amount
                  </th>
                  <th scope="col">Status</th>
                  <th scope="col">Created</th>
                </tr>
              </thead>
              <tbody>
                {charges.map((charge) => (
                  <ChargeRow key={charge.id} charge={charge} />
                ))}
              </tbody>
            </table>
          </TableRegion>
        </>
      )}
    </section>
  )
}
