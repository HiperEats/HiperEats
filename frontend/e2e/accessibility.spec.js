import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'
import { ACCOUNTS, AVAILABLE_SCOOTERS, FLEET_STATE, logInAs, scooter, shiftToday, STORES, stubApi } from './api'

// Automated accessibility checks of the web UI (HE-479, guideline T8). axe checks each page of every
// role in a real browser (Chromium) against WCAG 2.1 A and AA, in the states a user sees: the empty
// form, the results, an error and an open confirmation. A test fails on any serious or critical
// violation; minor and moderate ones are attached to the report with the rest of the results, so
// they are recorded without blocking.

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
      '/api/v1/sessions': {
        status: 401,
        body: { title: 'Unauthorized', status: 401, detail: 'Wrong email or password' },
      },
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

  test('whenTheOperatorRegistersAScooter_thenTheFormHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/stores': STORES })
    await logInAs(page, 'OPERATOR')
    await page.goto('/scooters/new')
    await expect(page.getByRole('heading', { name: 'Register scooter' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'empty form')

    await page.getByRole('button', { name: /register/i }).click()
    await expectNoSeriousViolations(page, testInfo, 'invalid fields')
  })

  test('whenTheFleetStateIsShown_thenItHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/stores/fleet-state': FLEET_STATE })
    await logInAs(page, 'OPERATOR')
    await page.goto('/fleet')
    await expect(page.getByRole('region', { name: 'Aveiro' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'fleet of two stores')
  })

  test('whenTheCourierSearchesAvailableScooters_thenTheResultsHaveNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page, { '/api/v1/scooters?available=true&deliveryDistanceKm=1.5': AVAILABLE_SCOOTERS })
    await logInAs(page, 'COURIER')
    await page.goto('/available-scooters')
    await page.getByLabel('Delivery distance (km)').fill('1.5')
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

  test('whenARoleOpensAPageOfAnotherRole_thenTheForbiddenPageHasNoSeriousViolations', async ({ page }, testInfo) => {
    await stubApi(page)
    await logInAs(page, 'COURIER')
    await page.goto('/accounts')
    await expect(page.getByRole('heading', { name: 'Forbidden' })).toBeVisible()
    await expectNoSeriousViolations(page, testInfo, 'forbidden page')
  })
})
