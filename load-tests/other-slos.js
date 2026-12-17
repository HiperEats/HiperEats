// The SLOs of the specification that critical-flows.js does not cover (HE-862): no double booking (SLO3),
// and the operator dashboard and the reports with 20 concurrent users (SLO4). The limits are those of
// docs/slos.md: change a value there first, then here. How to prepare the data and run it: README.md.
import { check, fail, sleep } from 'k6'
import http from 'k6/http'
import { Counter } from 'k6/metrics'

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'
const PASSWORD = __ENV.DEMO_PASSWORD
const RESULTS_DIR = __ENV.RESULTS_DIR || 'results'

// SLO4. A shorter run only checks the script.
const USERS = 20
const DURATION_S = Number(__ENV.DURATION_S || 300)
const P95_MS = 1000
const REPORT_DAYS = 30

// SLO3: one request of each courier of prepare.sh, all for the same scooter.
const COURIERS = 50
const SCOOTER = 'LT-01'

const day = (daysAgo) => new Date(Date.now() - daysAgo * 24 * 3600 * 1000).toISOString().slice(0, 10)

const ALL_PAGES = {
  operator_dashboard: { path: '/api/v1/stores/fleet-state', user: 'operator' },
  usage_report: { path: `/api/v1/reports/usage?from=${day(REPORT_DAYS)}&to=${day(0)}`, user: 'manager' },
  performance_report: { path: '/api/v1/reports/performance', user: 'manager' },
}
// The pages to measure, separated by commas: without Prometheus (staging), leave performance_report out.
const SELECTED = (__ENV.PAGES || Object.keys(ALL_PAGES).join(',')).split(',')
const PAGES = Object.fromEntries(SELECTED.map((page) => [page, ALL_PAGES[page]]))
const NOT_MEASURED = Object.keys(ALL_PAGES).filter((page) => !PAGES[page])

const accepted = new Counter('same_scooter_accepted')
const refused = new Counter('same_scooter_refused')

function thresholds() {
  const all = {
    same_scooter_accepted: ['count==1'],
    same_scooter_refused: [`count==${COURIERS - 1}`],
  }
  for (const page of Object.keys(PAGES)) {
    all[`http_req_duration{page:${page}}`] = [`p(95)<${P95_MS}`]
    // Not SLOs: they show that the run measured the page. A refusal is fast, and a threshold with no
    // samples passes.
    all[`checks{page:${page}}`] = ['rate>0.99']
    all[`http_reqs{page:${page}}`] = [`count>=${USERS}`]
  }
  return all
}

export const options = {
  setupTimeout: '3m',
  summaryTrendStats: ['min', 'avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: thresholds(),
  scenarios: {
    same_scooter: {
      executor: 'per-vu-iterations',
      exec: 'startTheSameUse',
      vus: COURIERS,
      iterations: 1,
    },
    pages: {
      executor: 'constant-vus',
      exec: 'openPages',
      vus: USERS,
      duration: `${DURATION_S}s`,
    },
  },
}

const bearer = (token) => ({ Authorization: `Bearer ${token}` })
const courier = (number) => `load.courier${String(number).padStart(2, '0')}`

function logIn(user) {
  const response = http.post(
    `${BASE_URL}/api/v1/sessions`,
    JSON.stringify({ email: `${user}@demo.hipereats.test`, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } },
  )
  if (response.status !== 200) {
    fail(`${user} cannot log in (status ${response.status}): run prepare.sh`)
  }
  return response.json('accessToken')
}

/** Logs the users in before the load and stops the run when the data is not ready. Not measured. */
export function setup() {
  if (!PASSWORD) {
    fail('Set DEMO_PASSWORD to the password of the demo accounts (load-tests/README.md)')
  }
  const couriers = []
  for (let number = 1; number <= COURIERS; number++) {
    couriers.push(logIn(courier(number)))
  }
  const tokens = { operator: logIn('operator'), manager: logIn('manager') }

  const usage = http.get(BASE_URL + ALL_PAGES.usage_report.path, { headers: bearer(tokens.manager) })
  if (usage.status !== 200 || !usage.json().some((store) => store.uses >= 1000)) {
    fail(`The usage report has too few uses (status ${usage.status}): run prepare.sh history`)
  }
  if (PAGES.performance_report) {
    const performance = http.get(BASE_URL + PAGES.performance_report.path, { headers: bearer(tokens.manager) })
    if (performance.status !== 200) {
      fail(`No technology metrics (status ${performance.status}): the stack needs Prometheus (README.md)`)
    }
  }
  const open = http.get(`${BASE_URL}/api/v1/orders?open=true`, { headers: bearer(couriers[0]) })
  const orders = open.status === 200 ? open.json().map((order) => order.id) : []
  if (orders.length < COURIERS) {
    fail(`${orders.length} open delivery orders instead of ${COURIERS}: run prepare.sh, then the test within the hour`)
  }
  // Every courier waits for this moment, so that the requests leave together.
  return { couriers, orders, tokens, startAt: Date.now() + 5000 }
}

export function startTheSameUse({ couriers, orders, startAt }) {
  const index = (__VU - 1) % COURIERS
  sleep(Math.max(0, startAt - Date.now()) / 1000)
  const response = http.post(
    `${BASE_URL}/api/v1/bookings`,
    // Each courier their own order, so that only the scooter is disputed.
    JSON.stringify({ scooterCode: SCOOTER, orderId: orders[index] }),
    { headers: { ...bearer(couriers[index]), 'Content-Type': 'application/json' } },
  )
  accepted.add(response.status === 201 ? 1 : 0)
  refused.add(response.status === 409 ? 1 : 0)
}

/** Each user opens the dashboard and the two reports, then waits 1 s. */
export function openPages({ tokens }) {
  for (const [page, { path, user }] of Object.entries(PAGES)) {
    const response = http.get(BASE_URL + path, { headers: bearer(tokens[user]), tags: { page, name: page } })
    // The tags of a request do not reach the checks.
    check(response, { [`${page}: 200`]: (r) => r.status === 200 }, { page })
  }
  sleep(1)
}

/** A table for the console and the evidence, and every metric in JSON. */
export function handleSummary(data) {
  const value = (metric, stat) => data.metrics[metric]?.values[stat] ?? 0
  const verdict = (...metrics) =>
    metrics.every((metric) => Object.values(data.metrics[metric]?.thresholds ?? { none: { ok: false } }).every((t) => t.ok))
      ? 'pass'
      : '**FAIL**'

  const rows = Object.keys(PAGES).map((page) => {
    const tag = `{page:${page}}`
    const cells = [
      page,
      value(`http_reqs${tag}`, 'count'),
      `${value(`http_req_duration${tag}`, 'p(95)').toFixed(0)} ms`,
      `< ${P95_MS} ms`,
      `${(value(`checks${tag}`, 'rate') * 100).toFixed(2)} %`,
      verdict(`http_req_duration${tag}`, `checks${tag}`, `http_reqs${tag}`),
    ]
    return `| ${cells.join(' | ')} |`
  })
  const summary = [
    '# k6 test of SLO3 and SLO4 (HE-862)',
    '',
    `${new Date().toISOString()}, ${BASE_URL}`,
    '',
    `## SLO3: ${COURIERS} concurrent requests for the same scooter`,
    '',
    '| Accepted (201) | SLO | Refused (409) | SLO | Result |',
    '|---|---|---|---|---|',
    `| ${value('same_scooter_accepted', 'count')} | 1 | ${value('same_scooter_refused', 'count')} | ${COURIERS - 1} | ${verdict('same_scooter_accepted', 'same_scooter_refused')} |`,
    '',
    `## SLO4: dashboard and reports, ${USERS} concurrent users, ${DURATION_S} s`,
    '',
    '| Page | Requests | p95 | SLO | Expected answers | Result |',
    '|---|---|---|---|---|---|',
    ...rows,
    ...NOT_MEASURED.map((page) => `| ${page} | - | - | < ${P95_MS} ms | - | not measured |`),
    '',
  ].join('\n')

  // setup_data has the access tokens: never write it.
  const { setup_data: _tokens, ...metrics } = data
  return {
    stdout: `\n${summary}\n`,
    [`${RESULTS_DIR}/other-slos.md`]: summary,
    [`${RESULTS_DIR}/other-slos.json`]: JSON.stringify(metrics, null, 2),
  }
}
