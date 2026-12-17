// Synthetic answers of the API for the accessibility checks (HE-479), with the shapes the backend
// gives (the same as the component tests). Every /api call is answered here, in the browser: an
// unexpected one answers 404, so a page never waits for a backend that is not there.

export const STORES = [
  { id: 1, name: 'Aveiro' },
  { id: 2, name: 'Ílhavo' },
]

export const ACCOUNTS = [
  { id: 1, email: 'admin@example.test', name: 'Sofia', role: 'ADMIN', storeId: null, active: true },
  { id: 7, email: 'rita@example.test', name: 'Rita Silva', role: 'COURIER', storeId: 1, active: true },
  { id: 8, email: 'tiago@example.test', name: null, role: 'TECHNICIAN', storeId: 1, active: false },
]

export const FLEET_STATE = [
  {
    storeId: 1,
    storeName: 'Aveiro',
    scootersByState: { INACTIVE: 1, AVAILABLE: 3, RESERVED: 0, IN_USE: 2, MAINTENANCE: 2 },
    inMaintenance: [
      { code: 'AV-04', type: 'STANDARD', state: 'MAINTENANCE', batteryPercent: null },
      { code: 'AV-05', type: 'STANDARD', state: 'MAINTENANCE', batteryPercent: 40 },
    ],
    lowBattery: [
      { code: 'AV-02', type: 'LONG_RANGE', state: 'AVAILABLE', batteryPercent: 12 },
      { code: 'AV-06', type: 'STANDARD', state: 'IN_USE', batteryPercent: 15 },
    ],
  },
  {
    storeId: 2,
    storeName: 'Ílhavo',
    scootersByState: { INACTIVE: 0, AVAILABLE: 0, RESERVED: 0, IN_USE: 0, MAINTENANCE: 0 },
    inMaintenance: [],
    lowBattery: [],
  },
]

/** The scooters whose unlock command stayed unacknowledged (HE-63). */
export const UNLOCK_PENDING = [
  { scooterCode: 'AV-01', storeId: 1, storeName: 'Aveiro', firstSentAt: '2026-12-14T19:40:00Z' },
  { scooterCode: 'IL-02', storeId: 2, storeName: 'Ílhavo', firstSentAt: '2026-12-14T19:45:30Z' },
]

/** The open tickets by deadline (HE-62), one of each mark and reason. */
export const OPEN_TICKETS = [
  {
    id: 1,
    scooterCode: 'AV-02',
    storeName: 'Aveiro',
    reason: 'FAULT',
    faultCode: 'BRAKE',
    description: null,
    status: 'ASSIGNED',
    openedAt: '2026-12-10T11:00:00Z',
    dueAt: '2026-12-10T13:00:00Z',
    slaStatus: 'BREACHED',
    closable: true,
    technicianId: 8,
    technicianName: 'Tiago',
  },
  {
    id: 2,
    scooterCode: 'IL-01',
    storeName: 'Ílhavo',
    reason: 'OPERATOR_REPORT',
    faultCode: null,
    description: 'Brake lever is loose',
    status: 'OPEN',
    openedAt: '2026-12-10T12:00:00Z',
    dueAt: '2026-12-10T14:00:00Z',
    slaStatus: 'AT_RISK',
    technicianId: null,
    technicianName: null,
  },
  {
    id: 3,
    scooterCode: 'AV-05',
    storeName: 'Aveiro',
    reason: 'LOW_BATTERY',
    faultCode: null,
    description: null,
    status: 'OPEN',
    openedAt: '2026-12-10T14:30:00Z',
    dueAt: '2026-12-10T21:00:00Z',
    slaStatus: 'ON_TIME',
    technicianId: null,
    technicianName: null,
  },
]

/** The rules of use of HE-483, as in force before the chain manager changes them. */
export const RULES_OF_USE = { reservationValidityMinutes: 15, lowBatteryAlertLevelPercent: 15 }

/** The technology metrics of HE-485: one above its SLO, one with no data. */
export const TECHNOLOGY_METRICS = {
  measuredAt: '2026-12-12T15:30:00Z',
  windowMinutes: 5,
  metrics: [
    {
      id: 'START_USE',
      name: 'Start a use',
      kind: 'LATENCY',
      slo: 'SLO1',
      value: 620,
      unit: 'ms',
      limit: 500,
      aboveSlo: true,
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
      id: 'LOG_IN',
      name: 'Log in',
      kind: 'LATENCY',
      slo: 'SLO6',
      value: 230,
      unit: 'ms',
      limit: 1000,
      aboveSlo: false,
    },
    {
      id: 'LOG_IN_ERRORS',
      name: 'Log in',
      kind: 'SERVER_ERRORS',
      slo: 'SLO6',
      value: 2.5,
      unit: '%',
      limit: 1,
      aboveSlo: true,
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

/** The open delivery orders of the courier's store (HE-215). */
export const OPEN_ORDERS = [
  { id: 7, deliveryAddress: 'Rua Direita 10, Aveiro', deliveryDistanceKm: 1.5, createdAt: '2026-12-18T12:00:00Z' },
  { id: 8, deliveryAddress: 'Rua Nova 3, Aveiro', deliveryDistanceKm: 2.9, createdAt: '2026-12-18T12:01:00Z' },
]

export const AVAILABLE_SCOOTERS = [
  { code: 'AV-01', type: 'STANDARD', batteryPercent: 80 },
  { code: 'AV-08', type: 'LONG_RANGE', batteryPercent: 35 },
  { code: 'AV-03', type: 'STANDARD', batteryPercent: 12 },
]

/** The maintenance tickets of the operator (HE-202): one open, one assigned, one resolved. */
export const MAINTENANCE_TICKETS = [
  { id: 1, scooterCode: 'AV-04', reason: 'LOW_BATTERY', status: 'OPEN', technicianId: null },
  { id: 2, scooterCode: 'AV-05', reason: 'FAULT', status: 'ASSIGNED', technicianId: 22 },
  { id: 3, scooterCode: 'AV-06', reason: 'LOW_BATTERY', status: 'RESOLVED', technicianId: 21 },
]

/** The business KPIs of two stores in November 2026 (HE-484); Ílhavo has no data, so its KPIs are zero. */
export const BUSINESS_KPIS = [
  {
    storeId: 1,
    storeName: 'Aveiro',
    from: '2026-11-01',
    to: '2026-11-30',
    uses: 45,
    usesPerDay: 1.5,
    utilizationPercent: 3.13,
    slaCompliancePercent: 87.5,
    averageTimeToRepairMinutes: 95,
  },
  {
    storeId: 2,
    storeName: 'Ílhavo',
    from: '2026-11-01',
    to: '2026-11-30',
    uses: 0,
    usesPerDay: 0,
    utilizationPercent: 0,
    slaCompliancePercent: null,
    averageTimeToRepairMinutes: 0,
  },
]

/** The charges to the chain (HE-205): a damage charge paid, an overtime one Stripe refused, one pending. */
export const CHARGES = [
  {
    id: 3,
    bookingId: null,
    maintenanceTicketId: 1,
    type: 'DAMAGE',
    amount: 900,
    currency: 'EUR',
    status: 'PAID',
    chargedTo: 'CHAIN',
    scooterCode: 'AV-03',
    storeName: 'Aveiro',
    createdAt: '2026-12-13T15:05:00Z',
  },
  {
    id: 2,
    bookingId: 7,
    maintenanceTicketId: null,
    type: 'OVERTIME',
    amount: 2.5,
    currency: 'EUR',
    status: 'FAILED',
    chargedTo: 'CHAIN',
    scooterCode: 'AV-02',
    storeName: 'Aveiro',
    createdAt: '2026-12-12T18:40:00Z',
  },
  {
    id: 1,
    bookingId: 5,
    maintenanceTicketId: null,
    type: 'OVERTIME',
    amount: 0.5,
    currency: 'EUR',
    status: 'PENDING',
    chargedTo: 'CHAIN',
    scooterCode: 'IL-01',
    storeName: 'Ílhavo',
    createdAt: '2026-12-12T10:15:00Z',
  },
]

/** The active technicians an operator can assign a ticket to (HE-202). */
export const TECHNICIANS = [
  { id: 21, name: 'Ana Costa', email: 'ana@example.test' },
  { id: 22, name: null, email: 'bruno@example.test' },
]

/** The courier's use in progress (HE-34), with the battery of the scooter low (HE-199, BR8). */
export const USE_IN_PROGRESS = {
  id: 7,
  scooterCode: 'AV-01',
  status: 'IN_USE',
  deliveryAddress: 'Rua Direita 10, Aveiro',
  deliveryDistanceKm: 1.5,
  shiftId: 9,
  reservedAt: null,
  startedAt: '2026-12-09T19:00:00Z',
  lowBattery: true,
}

/** The courier's uses (HE-39): the one in progress first, then the past ones, newest first. */
export const MY_TRIPS = [
  {
    id: 9,
    scooterCode: 'AV-01',
    storeName: 'Aveiro',
    startedAt: '2026-12-15T10:00:00Z',
    endedAt: null,
    state: 'IN_PROGRESS',
    durationMinutes: 12,
    distanceKm: null,
    overtimeCharge: null,
  },
  {
    id: 8,
    scooterCode: 'AV-02',
    storeName: 'Aveiro',
    startedAt: '2026-12-14T09:00:00Z',
    endedAt: '2026-12-14T09:40:00Z',
    state: 'ENDED',
    durationMinutes: 40,
    distanceKm: 12.5,
    overtimeCharge: 2,
  },
  {
    id: 7,
    scooterCode: 'IL-01',
    storeName: 'Ílhavo',
    startedAt: '2026-12-12T18:00:00Z',
    endedAt: '2026-12-12T18:25:00Z',
    state: 'ENDED',
    durationMinutes: 25,
    distanceKm: 3.2,
    overtimeCharge: 0,
  },
]

/** The platform health the admin sees (HE-486), with the broker down so that the page shows a "Down". */
export const PLATFORM_HEALTH = {
  components: [
    { name: 'backend', up: true },
    { name: 'database', up: true },
    { name: 'mqtt-broker', up: false },
    { name: 'simulator', up: true },
  ],
  accountsByRole: { COURIER: 12, TECHNICIAN: 3, OPERATOR: 2, CHAIN_MANAGER: 0, ADMIN: 1 },
}

export function scooter(state) {
  return { code: 'AV-01', type: 'STANDARD', state, storeId: 1 }
}

/** Today in Lisbon (not in UTC: from 23:00 UTC in summer it is already the next day there), with two shifts, the first one now. */
export function shiftToday() {
  const now = Date.now()
  const iso = (ms) => new Date(ms).toISOString()
  return {
    date: new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Lisbon' }).format(now),
    onShift: true,
    shifts: [
      { startsAt: iso(now - 3_600_000), endsAt: iso(now + 3_600_000), status: 'CURRENT' },
      { startsAt: iso(now + 5 * 3_600_000), endsAt: iso(now + 9 * 3_600_000), status: 'UPCOMING' },
    ],
  }
}

const REPLY = Symbol('reply')

/** An answer with its own status, for example an error: reply(500, { title: 'Internal Server Error' }). */
export function reply(status, body) {
  return { [REPLY]: true, status, body }
}

/**
 * Answers the API calls of the page: `answers` maps a path (with its query) to the body of a 200
 * answer, or to reply(status, body). A body is never read as a status, even with a field "status"
 * (a ticket { id: 3, status: 'OPEN' } is a body). /api/status answers UP.
 */
export async function stubApi(page, answers = {}) {
  await page.route('**/api/**', (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname + url.search
    if (path === '/api/status') {
      return route.fulfill({ json: { status: 'UP' } })
    }
    if (Object.hasOwn(answers, path)) {
      const answer = answers[path]
      const { status, body } = answer?.[REPLY] ? answer : { status: 200, body: answer }
      return route.fulfill({ status, json: body })
    }
    return route.fulfill({ status: 404, json: { title: 'Not Found', status: 404 } })
  })
}

/** Opens the app logged in with this role: the session the log-in page keeps (HE-184). */
export async function logInAs(page, role, email = 'user@example.test') {
  const session = {
    accessToken: `token-of-${role}`,
    expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    email,
    role,
  }
  await page.addInitScript((value) => {
    sessionStorage.setItem('hipereats.session', value)
  }, JSON.stringify(session))
}
