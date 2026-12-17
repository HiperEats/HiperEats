import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'
import {
  ACCOUNTS,
  AVAILABLE_SCOOTERS,
  OPEN_ORDERS,
  BUSINESS_KPIS,
  CHARGES,
  FLEET_STATE,
  logInAs,
  MAINTENANCE_TICKETS,
  MY_TRIPS,
  OPEN_TICKETS,
  PLATFORM_HEALTH,
  reply,
  RULES_OF_USE,
  scooter,
  shiftToday,
  STORES,
  stubApi,
  TECHNICIANS,
  TECHNOLOGY_METRICS,
  UNLOCK_PENDING,
  USE_IN_PROGRESS,
} from './api'

// Automated accessibility checks of the web UI (HE-479, guideline T8). axe checks the pages of every
// role (and the home page with the menu of each role) in a real browser (Chromium) against WCAG 2.1 A
// and AA, in the states a user sees: the empty form, the results, an empty list, an error and an open
// confirmation. A test fails on any serious or critical violation; minor and moderate ones are
// attached to the report with the rest of the results, so they are recorded without blocking.

const WCAG_21_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']
const BLOCKING = ['serious', 'critical']

/** Runs axe on the page as it is now, attaches the results to the report and fails on serious ones. */
async function expectNoSeriousViolations(page, testInfo, state) {
  const results = await new AxeBuilder({ page }).withTags(WCAG_21_AA).analyze()
  await testInfo.attach(`axe results (${state})`, {
    body: JSON.stringify(results, null, 2),
    contentType: 'application/json',
  })
  const blocking = results.violations
    .filter((violation) => BLOCKING.includes(violation.impact))
    .map(({ id, impact, help, nodes }) => ({ id, impact, help, targets: nodes.map((node) => node.target.join(' ')) }))
  expect(blocking, `serious or critical violations of WCAG 2.1 AA (${state})`).toEqual([])
}

test.describe('Accessibility of the web UI (HE-479)', () => {
  test('whenTheLogInPageIsShown_thenItHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page)
    await page.goto('/login')
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'empty form')
  })

  test('whenTheLogInIsRefused_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/sessions': reply(401, { title: 'Unauthorized', status: 401, detail: 'Wrong email or password' }),
    })
    await page.goto('/login')
    await page.getByLabel('Email').fill('rita@example.test')
    await page.getByLabel('Password').fill('wrong-password')
    await page.getByTestId('login-submit').click()
    await expect(page.getByTestId('login-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'log-in refused')
  })

  test('whenTheAdminOpensTheAccounts_thenTheListAndTheFormHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/users': ACCOUNTS, '/api/v1/stores': STORES })
    await logInAs(page, 'ADMIN')
    await page.goto('/accounts')
    await expect(page.getByRole('row', { name: /rita@example.test/ })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'accounts and create form')

    await page.getByTestId('toggle-7').click()
    await expect(page.getByTestId('confirm-7')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'deactivation confirmation')
  })

  test('whenTheAdminOpensThePlatformHealth_thenTheTablesHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/admin/platform-health': PLATFORM_HEALTH })
    await logInAs(page, 'ADMIN')
    await page.goto('/platform-health')
    await expect(page.getByRole('table', { name: 'Components' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'platform health with the broker down')
  })

  test('whenThePlatformHealthCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/admin/platform-health': reply(500, { title: 'Internal Server Error', status: 500 }),
    })
    await logInAs(page, 'ADMIN')
    await page.goto('/platform-health')
    await expect(page.getByTestId('platform-health-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'platform health cannot be loaded')
  })

  test('whenTheOperatorFindsAScooter_thenThePageAndTheRetireConfirmationHaveNoSeriousViolations', async ({
    page,
  }, testInfo) => {
    await stubApi(page, { '/api/v1/scooters/AV-01': scooter('INACTIVE'), '/api/v1/stores': STORES })
    await logInAs(page, 'OPERATOR')
    await page.goto('/scooters')
    await expect(page.getByLabel('Scooter code')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'empty search')

    await page.getByLabel('Scooter code').fill('AV-01')
    await page.getByTestId('find-submit').click()
    await expect(page.getByTestId('scooter')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'scooter found, with disabled buttons and their hints')

    await page.getByTestId('scooter-retire').click()
    await expect(page.getByTestId('retire-confirmation')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'retire confirmation')
  })

  test('whenTheOperatorSendsAScooterToMaintenance_thenTheFormAndItsErrorHaveNoSeriousViolations', async ({
    page,
  }, testInfo) => {
    await stubApi(page, { '/api/v1/scooters/AV-01': scooter('AVAILABLE'), '/api/v1/stores': STORES })
    await logInAs(page, 'OPERATOR')
    await page.goto('/scooters')
    await page.getByLabel('Scooter code').fill('AV-01')
    await page.getByTestId('find-submit').click()
    await expect(page.getByTestId('scooter')).toBeVisible()

    await page.getByTestId('scooter-maintenance').click()
    await expect(page.getByTestId('maintenance-form')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'maintenance form')

    await page.getByTestId('maintenance-submit').click()
    await expect(page.getByTestId('maintenance-reason-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'maintenance form without a reason')
  })

  test('whenTheOperatorRegistersAScooter_thenTheFormHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/stores': STORES })
    await logInAs(page, 'OPERATOR')
    await page.goto('/scooters/new')
    await expect(page.getByRole('heading', { name: 'Register scooter' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'empty form')

    await page.getByRole('button', { name: /register/i }).click()
    await expect(page.getByTestId('register-code-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'invalid fields')
  })

  test('whenTheOperatorRegistersAStore_thenTheFormHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {})
    await logInAs(page, 'OPERATOR')
    await page.goto('/stores/new')
    await expect(page.getByRole('heading', { name: 'Register store' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'empty form')

    await page.getByRole('button', { name: /register/i }).click()
    await expect(page.getByTestId('store-name-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'invalid fields')
  })

  test('whenTheFleetStateIsShown_thenItHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/stores/fleet-state': FLEET_STATE })
    await logInAs(page, 'OPERATOR')
    await page.goto('/fleet')
    await expect(page.getByRole('region', { name: 'Aveiro' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'fleet of two stores')
  })

  test('whenTheOperatorOpensTheMaintenanceTickets_thenTheTableAndTheChoicesHaveNoSeriousViolations', async ({
    page,
  }, testInfo) => {
    await stubApi(page, { '/api/v1/maintenance-tickets': MAINTENANCE_TICKETS, '/api/v1/technicians': TECHNICIANS })
    await logInAs(page, 'OPERATOR')
    await page.goto('/maintenance-tickets')
    await expect(page.getByRole('table')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'open, assigned and resolved tickets')
  })

  test('whenTheOperatorOpensTheUnlockCommands_thenTheListHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/scooters?unlockPending=true': UNLOCK_PENDING })
    await logInAs(page, 'OPERATOR')
    await page.goto('/unlock-commands')
    await expect(page.getByRole('list', { name: 'Unlock commands' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'two unacknowledged unlock commands')
  })

  test('whenTheCourierSearchesAvailableScooters_thenTheResultsHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/orders?open=true': OPEN_ORDERS,
      '/api/v1/bookings?active=true': [],
      '/api/v1/scooters?available=true&orderId=7': AVAILABLE_SCOOTERS,
    })
    await logInAs(page, 'COURIER')
    await page.goto('/available-scooters')
    await page.getByLabel('Delivery order').selectOption('7')
    await page.getByRole('button', { name: 'Search' }).click()
    await expect(page.getByRole('list', { name: 'Available scooters' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'three scooters found')
  })

  test('whenTheCourierOpensMyShift_thenItHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/couriers/me/shift': shiftToday() })
    await logInAs(page, 'COURIER')
    await page.goto('/my-shift')
    await expect(page.getByRole('list', { name: 'Shifts today' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'on shift')
  })

  test('whenTheCourierOpensMyUse_thenTheUseTheLowBatteryAlertAndTheRefusalHaveNoSeriousViolations', async ({
    page,
  }, testInfo) => {
    await stubApi(page, {
      '/api/v1/bookings?active=true': [USE_IN_PROGRESS],
      '/api/v1/bookings/7': reply(422, {
        title: 'Booking refused',
        status: 422,
        rule: 'BR12',
        detail: 'Scooter AV-01 is 51 m from its store, outside the parking area of 50 m',
      }),
    })
    await logInAs(page, 'COURIER')
    await page.goto('/my-use')
    await expect(page.getByRole('button', { name: 'End use' })).toBeVisible()
    await expect(page.getByTestId('low-battery')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'use in progress')
    await page.getByRole('button', { name: 'End use' }).click()
    await expect(page.getByTestId('end-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'end refused')
  })

  test('whenTheFleetStateCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/stores/fleet-state': reply(500, { title: 'Internal Server Error', status: 500 }) })
    await logInAs(page, 'OPERATOR')
    await page.goto('/fleet')
    await expect(page.getByTestId('fleet-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'fleet state not loaded')
  })

  test('whenNoScooterServesTheDelivery_thenTheEmptyListHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/orders?open=true': OPEN_ORDERS,
      '/api/v1/bookings?active=true': [],
      '/api/v1/scooters?available=true&orderId=8': [],
    })
    await logInAs(page, 'COURIER')
    await page.goto('/available-scooters')
    await page.getByLabel('Delivery order').selectOption('8')
    await page.getByRole('button', { name: 'Search' }).click()
    await expect(page.getByText('No scooter is available for this delivery.')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'no scooter found')
  })

  test('whenTheShiftCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/couriers/me/shift': reply(500, { title: 'Internal Server Error', status: 500 }) })
    await logInAs(page, 'COURIER')
    await page.goto('/my-shift')
    await expect(page.getByTestId('shift-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'shift not loaded')
  })

  test('whenTheCourierOpensMyTrips_thenTheUsesHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/bookings': MY_TRIPS })
    await logInAs(page, 'COURIER')
    await page.goto('/my-trips')
    await expect(page.getByRole('list', { name: 'My trips' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'use in progress and past uses')
  })

  test('whenTheTripsCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/bookings': reply(500, { title: 'Internal Server Error', status: 500 }) })
    await logInAs(page, 'COURIER')
    await page.goto('/my-trips')
    await expect(page.getByTestId('trips-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'trips not loaded')
  })

  /** The technician's home page: the open tickets (HE-62), with the menu of the role. */
  test('whenTheTechnicianLogsIn_thenTheTicketsAndMenuHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/maintenance-tickets': OPEN_TICKETS })
    await logInAs(page, 'TECHNICIAN')
    await page.goto('/')
    await expect(page.getByRole('heading', { name: 'Tickets' })).toBeVisible()
    await expect(page.getByTestId('ticket-mark')).toHaveCount(2)
    await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'technician home')
  })

  test('whenTheTicketsCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/maintenance-tickets': reply(500, { title: 'Internal Server Error', status: 500 }),
    })
    await logInAs(page, 'TECHNICIAN')
    await page.goto('/tickets')
    await expect(page.getByTestId('tickets-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'tickets not loaded')
  })

  /** The chain manager's home page (the reports) with the menu of the role. */
  test('whenTheChainManagerLogsIn_thenTheHomePageAndMenuHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page)
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/')
    await expect(page.getByRole('heading', { name: 'Reports' })).toBeVisible()
    await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'chain manager home')
  })

  /** HE-483: the form of the rules of use, with a value outside the limits and the error that says so. */
  test('whenTheRulesOfUseAreShown_thenTheFormHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/rules': RULES_OF_USE })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/rules-of-use')
    await expect(page.getByLabel('Reservation validity (minutes)')).toHaveValue('15')
    await expectNoSeriousViolations(page, testInfo, 'rules of use')

    await page.getByLabel('Reservation validity (minutes)').fill('61')
    await page.getByRole('button', { name: 'Save' }).click()
    await expect(page.getByTestId('rules-validity-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'rules of use with an invalid value')
  })

  test('whenTheRulesOfUseCannotBeRead_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/rules': reply(503, { title: 'Service Unavailable', status: 503 }) })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/rules-of-use')
    await expect(page.getByTestId('rules-load-failure')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'rules of use not loaded')
  })

  test('whenTheChainManagerAsksForTheKpis_thenThePeriodAndTheTableHaveNoSeriousViolations', async ({
    page,
  }, testInfo) => {
    await stubApi(page, { '/api/v1/reports/usage?from=2026-11-01&to=2026-11-30': BUSINESS_KPIS })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/reports')
    await page.getByLabel('From').fill('2026-11-01')
    await page.getByLabel('To').fill('2026-11-30')
    await page.getByRole('button', { name: 'Show KPIs' }).click()
    await expect(page.getByRole('table')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'KPIs of two stores')
  })

  /** The charges to the chain (HE-205), with each status mark, and the page with none. */
  test('whenTheChainManagerListsTheCharges_thenTheListHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/charges': reply(200, CHARGES) })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/charges')
    await expect(page.getByTestId('charge-3')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'charges')
  })

  test('whenThereAreNoCharges_thenTheEmptyListHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/charges': reply(200, []) })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/charges')
    await expect(page.getByText('There are no charges to the chain.')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'no charges')
  })

  /** HE-485: metrics above their SLO are highlighted, and one has no data. */
  test('whenTheTechnologyMetricsAreShown_thenTheyHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/reports/performance': TECHNOLOGY_METRICS })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/technology-metrics')
    await expect(page.getByRole('table', { name: /API latency/ })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'technology metrics, one above its SLO')
  })

  test('whenTheTechnologyMetricsCannotBeRead_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, {
      '/api/v1/reports/performance': reply(503, {
        title: 'Service Unavailable',
        status: 503,
        detail: 'The platform metrics cannot be read right now. Try again in a few seconds.',
      }),
    })
    await logInAs(page, 'CHAIN_MANAGER')
    await page.goto('/technology-metrics')
    await expect(page.getByTestId('metrics-error')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'technology metrics unavailable')
  })

  /** HE-206: the charges to the chain could not be loaded (US26). */
  test('whenTheChargesCannotBeLoaded_thenTheErrorHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/charges': reply(500, { title: 'Internal Server Error', status: 500 }) })
    await logInAs(page, 'ADMIN')
    await page.goto('/charges')
    await expect(page.getByTestId('charges-message')).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'charges not loaded')
  })

  test('whenARoleOpensAPageOfAnotherRole_thenTheForbiddenPageHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page)
    await logInAs(page, 'COURIER')
    await page.goto('/accounts')
    await expect(page.getByRole('heading', { name: 'Forbidden' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'forbidden page')
  })
})
