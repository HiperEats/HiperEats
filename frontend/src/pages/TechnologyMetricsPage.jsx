import { TableRegion } from '../components/UI'
import { useEffect, useState } from 'react'
import { apiFetch, problemMessage } from '../api/client'
import './TechnologyMetricsPage.css'

const PERFORMANCE = '/api/v1/reports/performance'
const LOAD_FAILED = 'The technology metrics could not be loaded. Try again.'

/** The groups of the page, in the words of the story (HE-485). */
const GROUPS = [
  { kind: 'LATENCY', title: 'API latency (p95)' },
  { kind: 'SERVER_ERRORS', title: 'Server errors' },
  { kind: 'TELEMETRY_LAG', title: 'Telemetry lag (p95)' },
]

/** The value as the backend rounded it (2 decimals), so the highlight matches what is shown. */
function formatNumber(value) {
  return new Intl.NumberFormat('en', { maximumFractionDigits: 2 }).format(value)
}

function formatValue(metric) {
  return metric.value == null ? '—' : `${formatNumber(metric.value)} ${metric.unit}`
}

function statusOf(metric) {
  if (metric.value == null) {
    return 'No data'
  }
  return metric.aboveSlo ? 'Above SLO' : 'Within SLO'
}

function MetricTable({ title, metrics }) {
  return (
    <TableRegion label={title}>
      <table className="metrics-table">
        <caption>{title}</caption>
        <thead>
          <tr>
            <th scope="col">Metric</th>
            <th scope="col">Value</th>
            <th scope="col">SLO</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {metrics.map((metric) => (
            <tr key={metric.id} className={metric.aboveSlo ? 'metric-above-slo' : undefined}>
              <th scope="row">{metric.name}</th>
              <td data-testid="metric-value">{formatValue(metric)}</td>
              <td data-testid="metric-slo">{`${metric.slo}: ≤ ${formatNumber(metric.limit)} ${metric.unit}`}</td>
              <td data-testid="metric-status" className="metric-status">
                {statusOf(metric)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </TableRegion>
  )
}

function plural(count, one, many) {
  return `${count} ${count === 1 ? one : many}`
}

/** What the rows say together: the metrics above their SLO first, then those with no data. */
function verdictOf(metrics) {
  const above = metrics.filter((metric) => metric.aboveSlo).length
  const noData = metrics.filter((metric) => metric.value == null).length
  if (noData === metrics.length) {
    return { tone: 'none', text: 'No metric has data yet: there were no requests to measure.' }
  }
  const parts = []
  if (above > 0) {
    parts.push(plural(above, 'metric above its SLO', 'metrics above their SLO'))
  }
  if (noData > 0) {
    parts.push(plural(noData, 'metric has no data', 'metrics have no data'))
  }
  if (parts.length === 0) {
    return { tone: 'within', text: 'Every metric meets its SLO.' }
  }
  return { tone: above > 0 ? 'above' : 'none', text: `${parts.join('; ')}.` }
}

function Summary({ report }) {
  const { tone, text } = verdictOf(report.metrics)
  const time = new Intl.DateTimeFormat('en-GB', { timeStyle: 'medium', timeZone: 'Europe/Lisbon' }).format(
    new Date(report.measuredAt),
  )
  return (
    <p className={`metrics-summary metrics-summary-${tone}`} data-testid="metrics-summary">
      {text} Measured over the last {report.windowMinutes} minutes, at {time}.
    </p>
  )
}

/**
 * API latency, server errors and telemetry lag against their SLOs, for the chain manager and the
 * admin (HE-485). The values come from the platform metrics in Prometheus (HE-478); the backend says
 * which are above their SLO, and the page highlights them with words as well as colour.
 */
export default function TechnologyMetricsPage({ title }) {
  const [report, setReport] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)

  // Each Refresh changes the key, which reads the metrics again.
  const [reads, setReads] = useState(0)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch(PERFORMANCE)
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          const message = await problemMessage(response, LOAD_FAILED)
          if (current) {
            setError(message)
          }
          return
        }
        const body = await response.json()
        if (current) {
          setReport(body)
          setError(null)
        }
      } catch {
        if (current) {
          setError(LOAD_FAILED)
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
  }, [reads])

  return (
    <section className="metrics-page">
      <div className="metrics-header">
        <h2>{title}</h2>
        <button
          type="button"
          onClick={() => {
            setLoading(true)
            setReads((count) => count + 1)
          }}
          disabled={loading}
        >
          Refresh
        </button>
      </div>
      {error && (
        <p role="alert" className="error" data-testid="metrics-error">
          {error}
        </p>
      )}
      {report === null && !error && <p>Loading the technology metrics…</p>}
      {report && !error && (
        <>
          <Summary report={report} />
          {GROUPS.map(({ kind, title: groupTitle }) => {
            const metrics = report.metrics.filter((metric) => metric.kind === kind)
            return metrics.length === 0 ? null : <MetricTable key={kind} title={groupTitle} metrics={metrics} />
          })}
        </>
      )}
    </section>
  )
}
