import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-485: the technology-facing metrics against their SLOs. */
const PERFORMANCE = '/api/v1/reports/performance'

const METRICS = {
  measuredAt: '2026-12-12T15:30:00Z',
  windowMinutes: 5,
  metrics: [
    {
      id: 'START_USE',
      name: 'Start a use',
      kind: 'LATENCY',
      slo: 'SLO1',
      value: 620.45,
      unit: 'ms',
      limit: 500,
      aboveSlo: true,
    },
    {
      id: 'LOG_IN',
      name: 'Log in',
      kind: 'LATENCY',
      slo: 'SLO6',
      value: 230.25,
      unit: 'ms',
      limit: 1000,
      aboveSlo: false,
    },
    {
      id: 'END_USE',
      name: 'End a use',
      kind: 'LATENCY',
      slo: 'SLO1',
      value: null,
      unit: 'ms',
      limit: 500,
      aboveSlo: false,
    },
    {
      id: 'START_USE_ERRORS',
      name: 'Start a use',
      kind: 'SERVER_ERRORS',
      slo: 'SLO5',
      value: 0.25,
      unit: '%',
      limit: 1,
      aboveSlo: false,
    },
    {
      id: 'API_SERVER_ERRORS',
      name: 'Whole API',
      kind: 'SERVER_ERRORS',
      slo: 'SLO5',
      value: 0.4,
      unit: '%',
      limit: 1,
      aboveSlo: false,
    },
    {
      id: 'TELEMETRY_LAG',
      name: 'Scooter telemetry',
      kind: 'TELEMETRY_LAG',
      slo: 'SLO2',
      value: 1.5,
      unit: 's',
      limit: 5,
      aboveSlo: false,
    },
  ],
}

async function openPage(response, role = 'CHAIN_MANAGER') {
  stubApi({ [PERFORMANCE]: response })
  loggedInAs(role)
  renderAt('/technology-metrics')
  await screen.findByRole('heading', { name: 'Technology metrics' })
}

const TABLES = { LATENCY: /API latency/, SERVER_ERRORS: /Server errors/, TELEMETRY_LAG: /Telemetry lag/ }

function rowOf(name, kind = 'LATENCY') {
  const table = screen.getByRole('table', { name: TABLES[kind] })
  return within(table).getByRole('row', { name: new RegExp(`^${name}`) })
}

function cell(name, column, kind = 'LATENCY') {
  return within(rowOf(name, kind)).getByTestId(column).textContent
}

describe('TechnologyMetricsPage (HE-485)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it.each(['CHAIN_MANAGER', 'ADMIN'])('when %s opens it, shows one row per metric', async (role) => {
    await openPage(json(200, METRICS), role)

    expect(await screen.findByRole('table', { name: /API latency/ })).toBeInTheDocument()
    for (const name of ['Start a use', 'Log in', 'End a use']) {
      expect(rowOf(name)).toBeInTheDocument()
    }
    expect(rowOf('Start a use', 'SERVER_ERRORS')).toBeInTheDocument()
    expect(rowOf('Whole API', 'SERVER_ERRORS')).toBeInTheDocument()
    expect(rowOf('Scooter telemetry', 'TELEMETRY_LAG')).toBeInTheDocument()
  })

  it('groups the metrics as latency, server errors and telemetry lag', async () => {
    await openPage(json(200, METRICS))
    const latency = await screen.findByRole('table', { name: /API latency/ })

    expect(within(latency).getAllByRole('row').length).toBe(4)
    expect(within(screen.getByRole('table', { name: /Server errors/ })).getAllByRole('row').length).toBe(3)
    expect(screen.getByRole('table', { name: /Telemetry lag/ })).toBeInTheDocument()
  })

  it('shows each value as the backend rounded it, with its unit, next to the highest value that meets its SLO', async () => {
    await openPage(json(200, METRICS))
    await screen.findByRole('table', { name: /API latency/ })

    expect(cell('Start a use', 'metric-value')).toBe('620.45 ms')
    expect(cell('Start a use', 'metric-slo')).toBe('SLO1: ≤ 500 ms')
    expect(cell('Start a use', 'metric-value', 'SERVER_ERRORS')).toBe('0.25 %')
    expect(cell('Whole API', 'metric-value', 'SERVER_ERRORS')).toBe('0.4 %')
    expect(cell('Whole API', 'metric-slo', 'SERVER_ERRORS')).toBe('SLO5: ≤ 1 %')
    expect(cell('Scooter telemetry', 'metric-value', 'TELEMETRY_LAG')).toBe('1.5 s')
    expect(cell('Scooter telemetry', 'metric-slo', 'TELEMETRY_LAG')).toBe('SLO2: ≤ 5 s')
  })

  it('highlights a metric above its SLO, in words and not only in colour', async () => {
    await openPage(json(200, METRICS))
    await screen.findByRole('table', { name: /API latency/ })

    expect(rowOf('Start a use')).toHaveClass('metric-above-slo')
    expect(cell('Start a use', 'metric-status')).toBe('Above SLO')
    expect(rowOf('Log in')).not.toHaveClass('metric-above-slo')
    expect(cell('Log in', 'metric-status')).toBe('Within SLO')
  })

  it('says that a metric with no requests in the window has no value', async () => {
    await openPage(json(200, METRICS))
    await screen.findByRole('table', { name: /API latency/ })

    expect(cell('End a use', 'metric-value')).toBe('—')
    expect(cell('End a use', 'metric-status')).toBe('No data')
    expect(rowOf('End a use')).not.toHaveClass('metric-above-slo')
  })

  it('says how many metrics are above their SLO, how many have no data, and over which window', async () => {
    await openPage(json(200, METRICS))

    const summary = await screen.findByTestId('metrics-summary')
    expect(summary).toHaveTextContent('1 metric above its SLO')
    expect(summary).toHaveTextContent('1 metric has no data')
    expect(summary).toHaveTextContent('last 5 minutes')
  })

  it('counts the metrics above their SLO in the plural', async () => {
    const twoAbove = {
      ...METRICS,
      metrics: METRICS.metrics.map((metric) => (metric.id === 'LOG_IN' ? { ...metric, aboveSlo: true } : metric)),
    }
    await openPage(json(200, twoAbove))

    expect(await screen.findByTestId('metrics-summary')).toHaveTextContent('2 metrics above their SLO')
  })

  it('says that every metric meets its SLO only when every metric has a value within it', async () => {
    const allWithin = {
      ...METRICS,
      metrics: METRICS.metrics.map((metric) => ({ ...metric, value: metric.limit, aboveSlo: false })),
    }
    await openPage(json(200, allWithin))

    expect(await screen.findByTestId('metrics-summary')).toHaveTextContent('Every metric meets its SLO')
  })

  it('does not say that every metric meets its SLO when none has data', async () => {
    const noData = {
      ...METRICS,
      metrics: METRICS.metrics.map((metric) => ({ ...metric, value: null, aboveSlo: false })),
    }
    await openPage(json(200, noData))

    const summary = await screen.findByTestId('metrics-summary')
    expect(summary).toHaveTextContent('No metric has data')
    expect(summary).not.toHaveTextContent('Every metric meets its SLO')
  })

  it('shows the reason of the backend when the metrics cannot be read', async () => {
    const detail = 'The platform metrics cannot be read right now. Try again in a few seconds.'
    await openPage(json(503, { title: 'Service Unavailable', status: 503, detail }))

    expect(await screen.findByTestId('metrics-error')).toHaveTextContent(detail)
  })

  it('says the metrics could not be loaded when the backend cannot be reached', async () => {
    await openPage(() => Promise.reject(new TypeError('Failed to fetch')))

    expect(await screen.findByTestId('metrics-error')).toHaveTextContent(
      'The technology metrics could not be loaded. Try again.',
    )
  })

  it('says the metrics could not be loaded when the answer is not JSON', async () => {
    await openPage({ ok: false, status: 502, json: () => Promise.reject(new SyntaxError('Unexpected token <')) })

    expect(await screen.findByTestId('metrics-error')).toHaveTextContent(
      'The technology metrics could not be loaded. Try again.',
    )
  })

  it('shows the metrics after a refresh that works, without the earlier error', async () => {
    let prometheusUp = false
    await openPage(() => (prometheusUp ? json(200, METRICS) : json(503, { status: 503, detail: 'Prometheus is down' })))
    await screen.findByTestId('metrics-error')
    prometheusUp = true

    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }))

    expect(await screen.findByRole('table', { name: /API latency/ })).toBeInTheDocument()
    expect(screen.queryByTestId('metrics-error')).not.toBeInTheDocument()
  })

  it('reads the metrics again when asked to refresh', async () => {
    await openPage(json(200, METRICS))
    await screen.findByRole('table', { name: /API latency/ })
    const calls = () => fetch.mock.calls.filter(([url]) => url === PERFORMANCE).length
    const before = calls()

    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }))

    await vi.waitFor(() => expect(calls()).toBe(before + 1))
  })

  it.each(['COURIER', 'OPERATOR', 'TECHNICIAN'])('when %s opens it, the page is forbidden', async (role) => {
    stubApi({})
    loggedInAs(role)
    renderAt('/technology-metrics')

    expect(await screen.findByTestId('forbidden')).toBeInTheDocument()
  })
})
