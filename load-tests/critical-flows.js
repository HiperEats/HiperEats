// Load test of the critical flows of the MVP (HE-475). The thresholds are the SLOs of docs/slos.md:
// change a value there first, then here. How to prepare the data and run it: load-tests/README.md.
import { check, fail, sleep } from 'k6'
import exec from 'k6/execution'
import http from 'k6/http'
import { Rate } from 'k6/metrics'

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'
const PASSWORD = __ENV.DEMO_PASSWORD
const RESULTS_DIR = __ENV.RESULTS_DIR || 'results'

// The load of the SLOs: 50 concurrent users for 5 minutes. A shorter run only checks the script.
const USERS = 50
const DURATION_S = Number(__ENV.DURATION_S || 300)
const LOGINS = DURATION_S // 1 per second


// p95 in milliseconds and expected number of requests (null: as many as the users make).
const FLOWS = {
  reserve: { p95: 500, requests: USERS },
  start_use: { p95: 500, requests: USERS },
  login: { p95: 1000, requests: LOGINS },
  available_scooters: { p95: 500, requests: null },
  my_shift: { p95: 500, requests: null },
}

// No answer (status 0) or 5xx. http_req_failed does not fit: it also counts the refusals (4xx).
const serverErrors = new Rate('server_errors')

function thresholds() {
  const all = {}
  for (const [flow, { p95, requests }] of Object.entries(FLOWS)) {
    all[`http_req_duration{flow:${flow}}`] = [`p(95)<${p95}`]
    all[`server_errors{flow:${flow}}`] = ['rate<0.01']
    // Not SLOs: they show that the run measured the flow. Refusals are fast and are not errors, and a
    // threshold with no samples passes.
    all[`checks{flow:${flow}}`] = ['rate>0.99']
    all[`http_reqs{flow:${flow}}`] = [`count>=${requests || USERS}`]
  }
  return all
}

export const options = {
  setupTimeout: '3m',
  summaryTrendStats: ['min', 'avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: thresholds(),
  scenarios: {
    // 50 couriers looking at their shift and at the available scooters.
    browse: {
      executor: 'constant-vus',
      exec: 'browse',
      vus: USERS,
      duration: `${DURATION_S}s`,
    },
    // Each courier reserves a scooter and starts its use, spread over the run. Once each: a courier
    // has one active booking at a time (BR4), and a use cannot be ended yet (HE-34).
    book: {
      executor: 'constant-arrival-rate',
      exec: 'reserveAndStartUse',
      rate: 1,
      timeUnit: `${(DURATION_S * 1000) / USERS}ms`,
      duration: `${DURATION_S}s`,
      preAllocatedVUs: 10,
      maxVUs: USERS,
    },
    login: {
      executor: 'constant-arrival-rate',
      exec: 'logIn',
      rate: 1,
      timeUnit: '1s',
      duration: `${DURATION_S}s`,
      preAllocatedVUs: 10,
      maxVUs: USERS,
    },
  },
}

/** The couriers and scooters of prepare.sh, numbered from 01. */
const numbered = (index) => String(index + 1).padStart(2, '0')
const courierEmail = (index) => `load.courier${numbered(index)}@demo.hipereats.test`
const scooterCode = (index) => `LT-${numbered(index)}`

function postSession(index, params) {
  return http.post(
    `${BASE_URL}/api/v1/sessions`,
    JSON.stringify({ email: courierEmail(index), password: PASSWORD }),
    params,
  )
}

function params(flow, token) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  // name groups the requests of a flow whatever their URL.
  return { headers, tags: flow ? { flow, name: flow } : {} }
}

const getShift = (token, flow) => http.get(`${BASE_URL}/api/v1/couriers/me/shift`, params(flow, token))

/** The open delivery orders of the load test store (HE-215), 1.5 km away: prepare.sh loads one per courier. */
const getOrders = (token) => http.get(`${BASE_URL}/api/v1/orders?open=true`, params(null, token))

const getAvailable = (token, flow, orderId) =>
  http.get(`${BASE_URL}/api/v1/scooters?available=true&orderId=${orderId}`, params(flow, token))

/** The tags of a request do not reach custom metrics nor checks, so the flow is given again. */
function measure(flow, response, expectedStatus) {
  serverErrors.add(response.status === 0 || response.status >= 500, { flow })
  check(response, { [`${flow}: ${expectedStatus}`]: (r) => r.status === expectedStatus }, { flow })
}

/**
 * Logs the couriers in before the load (a token lasts 8 hours) and stops the run when the data is not
 * ready. These requests have no flow, so the thresholds do not count them.
 */
export function setup() {
  if (!PASSWORD) {
    fail('Set DEMO_PASSWORD to the password of the demo accounts (load-tests/README.md)')
  }
  const tokens = []
  for (let index = 0; index < USERS; index++) {
    const response = postSession(index, params())
    if (response.status !== 200) {
      fail(`${courierEmail(index)} cannot log in (status ${response.status}): run prepare.sh`)
    }
    tokens.push(response.json('accessToken'))
  }
  const shift = getShift(tokens[0])
  if (shift.status !== 200 || !shift.json('onShift')) {
    fail(`The couriers are not on shift (status ${shift.status}): run prepare.sh`)
  }
  const open = getOrders(tokens[0])
  const orders = open.status === 200 ? open.json().map((order) => order.id) : []
  if (orders.length < USERS) {
    fail(`${orders.length} open delivery orders instead of ${USERS}: run prepare.sh, then the test within the hour`)
  }
  const available = getAvailable(tokens[0], undefined, orders[0])
  const scooters = available.status === 200 ? available.json().length : 0
  if (scooters !== USERS) {
    fail(`${scooters} available scooters instead of ${USERS}: run prepare.sh before every run`)
  }
  return { tokens, orders }
}

export function browse({ tokens, orders }) {
  const token = tokens[exec.vu.idInTest % USERS]
  measure('my_shift', getShift(token, 'my_shift'), 200)
  // Listing for an order does not take it, so every courier can list for the same one.
  measure('available_scooters', getAvailable(token, 'available_scooters', orders[0]), 200)
  sleep(1)
}

export function reserveAndStartUse({ tokens, orders }) {
  const index = exec.scenario.iterationInTest
  if (index >= USERS) {
    return // every courier has started a use
  }
  const reservation = http.post(
    `${BASE_URL}/api/v1/bookings/reservations`,
    // Each courier its own order (HE-215): an order taken by another booking is refused.
    JSON.stringify({ scooterCode: scooterCode(index), orderId: orders[index] }),
    params('reserve', tokens[index]),
  )
  measure('reserve', reservation, 201)
  sleep(1)
  // No order: the use keeps the one of the reservation.
  const use = http.post(
    `${BASE_URL}/api/v1/bookings`,
    JSON.stringify({ scooterCode: scooterCode(index) }),
    params('start_use', tokens[index]),
  )
  measure('start_use', use, 201)
}

export function logIn() {
  const index = exec.scenario.iterationInTest % USERS
  measure('login', postSession(index, params('login')), 200)
}

/** A table for the console and the evidence, and every metric in JSON. */
export function handleSummary(data) {
  const value = (metric, stat) => data.metrics[metric]?.values[stat] ?? 0
  const passed = (metric) => Object.values(data.metrics[metric]?.thresholds ?? {}).every((t) => t.ok)
  const verdict = (ok) => (ok ? 'pass' : '**FAIL**')

  const rows = Object.entries(FLOWS).map(([flow, { p95, requests }]) => {
    const tag = `{flow:${flow}}`
    const errors = value(`server_errors${tag}`, 'rate') * 100
    const expected = value(`checks${tag}`, 'rate') * 100
    const ok = ['http_req_duration', 'server_errors', 'checks', 'http_reqs'].every((metric) => passed(metric + tag))
    const cells = [
      flow,
      value(`http_reqs${tag}`, 'count') + (requests ? ` of ${requests}` : ''),
      `${value(`http_req_duration${tag}`, 'p(95)').toFixed(0)} ms`,
      `< ${p95} ms`,
      `${errors.toFixed(2)} %`,
      '< 1 %',
      `${expected.toFixed(2)} %`,
      verdict(ok),
    ]
    return `| ${cells.join(' | ')} |`
  })
  const table = [
    '# k6 load test of the critical flows (HE-475)',
    '',
    `${new Date().toISOString()}, ${BASE_URL}, ${USERS} concurrent users, ${DURATION_S} s`,
    '',
    '| Flow | Requests | p95 | SLO | Server errors | SLO | Expected answers | Result |',
    '|---|---|---|---|---|---|---|---|',
    ...rows,
    '',
  ].join('\n')

  // setup_data has the access tokens of the couriers: never write it.
  const { setup_data: _tokens, ...metrics } = data
  return {
    stdout: `\n${table}\n`,
    [`${RESULTS_DIR}/summary.md`]: table,
    [`${RESULTS_DIR}/summary.json`]: JSON.stringify(metrics, null, 2),
  }
}
