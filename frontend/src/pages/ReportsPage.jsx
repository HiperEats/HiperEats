import { useState } from 'react'
import { CalendarRange, ChartColumn, Store } from 'lucide-react'
import { apiFetch, problemMessage } from '../api/client'
import { PageHeader, TableRegion } from '../components/UI'
import './ReportsPage.css'

// The business KPIs of each store in a period (HE-484), for the chain manager and the admin:
// GET /api/v1/reports/usage?from=YYYY-MM-DD&to=YYYY-MM-DD, both days included. The backend computes the
// KPIs and answers zero for a period with no data, and null for the SLA compliance when no ticket was due.

const REPORT = '/api/v1/reports/usage'
const FAILED = 'The KPIs could not be read. Try again.'
const NO_STORES = 'There are no stores.'

/** The day of the platform, Europe/Lisbon, whatever the zone of the browser. */
const LISBON_DAY = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

/** Today in Lisbon, as the date fields and the API write a day: 2026-11-01. */
function todayInLisbon() {
  const part = Object.fromEntries(LISBON_DAY.formatToParts(new Date()).map(({ type, value }) => [type, value]))
  return `${part.year}-${part.month}-${part.day}`
}

/** The first day of the month of today in Lisbon. */
function firstOfThisMonth() {
  return `${todayInLisbon().slice(0, 8)}01`
}

const decimal = (value) => Number(value).toFixed(2)

function Percentage({ value }) {
  return (
    <td>
      {`${decimal(value)} %`}
      <span className="kpi-track" aria-hidden="true" style={{ '--percent': `${value}%` }} />
    </td>
  )
}

export default function ReportsPage({ title }) {
  const [from, setFrom] = useState(firstOfThisMonth)
  const [to, setTo] = useState(todayInLisbon)
  // The KPIs shown and the period they are of, kept apart from the fields, which can change after.
  const [report, setReport] = useState(null)
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)

  async function show(event) {
    event.preventDefault()
    setBusy(true)
    setMessage(null)
    try {
      const response = await apiFetch(`${REPORT}?from=${from}&to=${to}`)
      if (response.ok) {
        setReport({ from, to, stores: await response.json() })
      } else {
        setReport(null)
        setMessage(await problemMessage(response, FAILED))
      }
    } catch {
      setReport(null)
      setMessage(FAILED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="reports-page">
      <PageHeader
        illustrated
        title={title}
        description="Compare scooter use and maintenance performance across stores."
      />
      <form className="panel report-period" onSubmit={show}>
        <h3>
          <CalendarRange aria-hidden="true" />
          Reporting period
        </h3>
        <label>
          From
          <input type="date" required value={from} onChange={(event) => setFrom(event.target.value)} />
        </label>
        <label>
          To
          <input type="date" required value={to} onChange={(event) => setTo(event.target.value)} />
        </label>
        <button type="submit" disabled={busy}>
          <ChartColumn aria-hidden="true" />
          Show KPIs
        </button>
      </form>
      {message && (
        <p role="alert" className="error" data-testid="kpis-message">
          {message}
        </p>
      )}
      {report?.stores.length === 0 && <p className="panel">{NO_STORES}</p>}
      {report?.stores.length > 0 && (
        <TableRegion label={title}>
          <table>
            <caption>
              <span>{`Business KPIs from ${report.from} to ${report.to}`}</span>
            </caption>
            <thead>
              <tr>
                <th scope="col">Store</th>
                <th scope="col">Uses</th>
                <th scope="col">Uses per day</th>
                <th scope="col">Utilization</th>
                <th scope="col">SLA compliance</th>
                <th scope="col">Average time to repair</th>
              </tr>
            </thead>
            <tbody>
              {report.stores.map((store) => (
                <tr key={store.storeId} data-testid={`kpis-${store.storeId}`}>
                  <th scope="row">
                    <span className="kpi-store">
                      <Store aria-hidden="true" />
                      {store.storeName}
                    </span>
                  </th>
                  <td>{store.uses}</td>
                  <td>{decimal(store.usesPerDay)}</td>
                  <Percentage value={store.utilizationPercent} />
                  {store.slaCompliancePercent === null ? (
                    <td aria-label="no tickets due">—</td>
                  ) : (
                    <Percentage value={store.slaCompliancePercent} />
                  )}
                  <td>{`${store.averageTimeToRepairMinutes} min`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </TableRegion>
      )}
    </section>
  )
}
