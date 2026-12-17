import { expect, test } from '@playwright/test'
import {
  ACCOUNTS,
  AVAILABLE_SCOOTERS,
  BUSINESS_KPIS,
  CHARGES,
  FLEET_STATE,
  logInAs,
  MAINTENANCE_TICKETS,
  MY_TRIPS,
  OPEN_ORDERS,
  OPEN_TICKETS,
  PLATFORM_HEALTH,
  RULES_OF_USE,
  scooter,
  STORES,
  stubApi,
  TECHNICIANS,
  TECHNOLOGY_METRICS,
  UNLOCK_PENDING,
  USE_IN_PROGRESS,
} from '../accessibility/api'

// Visual regression tests of the main pages of each role (HE-1428). Each test opens a page with the
// synthetic answers of the accessibility checks (e2e/accessibility/api.js) and a fixed clock, and
// compares a screenshot of the whole page with the reference in pages.spec.js-snapshots/. A page that
// changes its look by mistake fails the test, and the report shows the difference. An intended change
// updates the references in the same pull request: npm run test:visual -- --update-snapshots.

/** The time of the browser in every test, so that dates, default periods and shifts never move. */
const NOW = new Date('2026-12-15T10:30:00Z')

/** The courier's shifts on the day of NOW: the first one now, the second one later. */
const SHIFT_TODAY = {
  date: '2026-12-15',
  onShift: true,
  shifts: [
    { startsAt: '2026-12-15T09:30:00Z', endsAt: '2026-12-15T11:30:00Z', status: 'CURRENT' },
    { startsAt: '2026-12-15T15:30:00Z', endsAt: '2026-12-15T19:30:00Z', status: 'UPCOMING' },
  ],
}

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(NOW)
})

/** Compares the whole page, once it has loaded, with its reference screenshot. */
async function expectPageLooksTheSame(page, name) {
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page).toHaveScreenshot(`${name}.png`, { fullPage: true })
}

test.describe('Visual regression of the main pages (HE-1428)', () => {
  test('whenTheLogInPageIsShown_thenItLooksTheSame', async ({ page }) => {
    await stubApi(page)
    await page.goto('/login')
    await expectPageLooksTheSame(page, 'log-in')
  })

  test.describe('admin', () => {
    test('whenTheAdminOpensTheAccounts_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/users': ACCOUNTS, '/api/v1/stores': STORES })
      await logInAs(page, 'ADMIN')
      await page.goto('/accounts')
      await expect(page.getByRole('row', { name: /rita@example.test/ })).toBeVisible()
      await expectPageLooksTheSame(page, 'admin-accounts')
    })

    test('whenTheAdminOpensThePlatformHealth_thenItLooksTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/admin/platform-health': PLATFORM_HEALTH })
      await logInAs(page, 'ADMIN')
      await page.goto('/platform-health')
      await expect(page.getByRole('table', { name: 'Components' })).toBeVisible()
      await expectPageLooksTheSame(page, 'admin-platform-health')
    })
  })

  test.describe('operator', () => {
    test('whenTheOperatorOpensTheFleetState_thenItLooksTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/stores/fleet-state': FLEET_STATE })
      await logInAs(page, 'OPERATOR')
      await page.goto('/fleet')
      await expect(page.getByRole('region', { name: 'Aveiro' })).toBeVisible()
      await expectPageLooksTheSame(page, 'operator-fleet')
    })

    test('whenTheOperatorFindsAScooter_thenItLooksTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/scooters/AV-01': scooter('AVAILABLE'), '/api/v1/stores': STORES })
      await logInAs(page, 'OPERATOR')
      await page.goto('/scooters')
      await page.getByLabel('Scooter code').fill('AV-01')
      await page.getByTestId('find-submit').click()
      await expect(page.getByTestId('scooter')).toBeVisible()
      await expectPageLooksTheSame(page, 'operator-scooter')
    })

    test('whenTheOperatorOpensTheMaintenanceTickets_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/maintenance-tickets': MAINTENANCE_TICKETS, '/api/v1/technicians': TECHNICIANS })
      await logInAs(page, 'OPERATOR')
      await page.goto('/maintenance-tickets')
      await expect(page.getByRole('table')).toBeVisible()
      await expectPageLooksTheSame(page, 'operator-maintenance-tickets')
    })

    test('whenTheOperatorOpensTheUnlockCommands_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/scooters?unlockPending=true': UNLOCK_PENDING })
      await logInAs(page, 'OPERATOR')
      await page.goto('/unlock-commands')
      await expect(page.getByRole('list', { name: 'Unlock commands' })).toBeVisible()
      await expectPageLooksTheSame(page, 'operator-unlock-commands')
    })
  })

  test.describe('courier', () => {
    test('whenTheCourierSearchesAvailableScooters_thenTheResultsLookTheSame', async ({ page }) => {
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
      await expectPageLooksTheSame(page, 'courier-available-scooters')
    })

    test('whenTheCourierOpensMyUse_thenItLooksTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/bookings?active=true': [USE_IN_PROGRESS] })
      await logInAs(page, 'COURIER')
      await page.goto('/my-use')
      await expect(page.getByRole('button', { name: 'End use' })).toBeVisible()
      await expectPageLooksTheSame(page, 'courier-my-use')
    })

    test('whenTheCourierOpensMyShift_thenItLooksTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/couriers/me/shift': SHIFT_TODAY })
      await logInAs(page, 'COURIER')
      await page.goto('/my-shift')
      await expect(page.getByRole('list', { name: 'Shifts today' })).toBeVisible()
      await expectPageLooksTheSame(page, 'courier-my-shift')
    })

    test('whenTheCourierOpensMyTrips_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/bookings': MY_TRIPS })
      await logInAs(page, 'COURIER')
      await page.goto('/my-trips')
      await expect(page.getByRole('list', { name: 'My trips' })).toBeVisible()
      await expectPageLooksTheSame(page, 'courier-my-trips')
    })
  })

  test.describe('technician', () => {
    test('whenTheTechnicianOpensTheTickets_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/maintenance-tickets': OPEN_TICKETS })
      await logInAs(page, 'TECHNICIAN')
      await page.goto('/tickets')
      await expect(page.getByTestId('ticket-mark').first()).toBeVisible()
      await expectPageLooksTheSame(page, 'technician-tickets')
    })
  })

  test.describe('chain manager', () => {
    test('whenTheChainManagerAsksForTheKpis_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/reports/usage?from=2026-11-01&to=2026-11-30': BUSINESS_KPIS })
      await logInAs(page, 'CHAIN_MANAGER')
      await page.goto('/reports')
      await page.getByLabel('From').fill('2026-11-01')
      await page.getByLabel('To').fill('2026-11-30')
      await page.getByRole('button', { name: 'Show KPIs' }).click()
      await expect(page.getByRole('table')).toBeVisible()
      await expectPageLooksTheSame(page, 'chain-manager-reports')
    })

    test('whenTheChainManagerListsTheCharges_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/charges': CHARGES })
      await logInAs(page, 'CHAIN_MANAGER')
      await page.goto('/charges')
      await expect(page.getByTestId('charge-3')).toBeVisible()
      await expectPageLooksTheSame(page, 'chain-manager-charges')
    })

    test('whenTheChainManagerOpensTheRulesOfUse_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/rules': RULES_OF_USE })
      await logInAs(page, 'CHAIN_MANAGER')
      await page.goto('/rules-of-use')
      await expect(page.getByLabel('Reservation validity (minutes)')).toHaveValue('15')
      await expectPageLooksTheSame(page, 'chain-manager-rules-of-use')
    })

    test('whenTheChainManagerOpensTheTechnologyMetrics_thenTheyLookTheSame', async ({ page }) => {
      await stubApi(page, { '/api/v1/reports/performance': TECHNOLOGY_METRICS })
      await logInAs(page, 'CHAIN_MANAGER')
      await page.goto('/technology-metrics')
      await expect(page.getByRole('table', { name: /API latency/ })).toBeVisible()
      await expectPageLooksTheSame(page, 'chain-manager-technology-metrics')
    })
  })
})
