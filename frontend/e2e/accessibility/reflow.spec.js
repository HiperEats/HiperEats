import { expect, test } from '@playwright/test'
import { AVAILABLE_SCOOTERS, CHARGES, FLEET_STATE, OPEN_ORDERS, logInAs, stubApi } from './api'

test.use({ viewport: { width: 320, height: 720 } })

test('whenTheBackendIsAvailable_thenLoginShowsNoStatusMessage', async ({ page }) => {
  await stubApi(page)
  const status = page.waitForResponse('**/api/status')
  await page.goto('/login')
  await status
  await expect(page.getByRole('button', { name: 'Log in' })).toBeVisible()
  await expect(page.getByTestId('backend-status')).toBeHidden()
})

test('whenTheBackendIsUnavailable_thenLoginShowsTheWarning', async ({ page }) => {
  await page.route('**/api/status', (route) => route.fulfill({ status: 503 }))
  await page.goto('/login')
  await expect(page.getByText('Backend is unreachable')).toBeVisible()
})

async function expectPageToFit(page) {
  await page.evaluate(() => document.fonts.ready)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(page.viewportSize().width)
}

test('whenAnOperatorOpensTheFleetOnMobile_thenNavigationAndStoreCountsFit', async ({ page }) => {
  await stubApi(page, { '/api/v1/stores/fleet-state': FLEET_STATE })
  await logInAs(page, 'OPERATOR')
  await page.goto('/fleet')
  await expect(page.getByRole('region', { name: 'Aveiro' })).toBeVisible()
  await expectPageToFit(page)
  for (const entry of await page.getByRole('navigation').getByRole('link').all()) {
    await expect(entry).toBeInViewport({ ratio: 1 })
  }
})

async function searchAvailableScooters(page) {
  await stubApi(page, {
    '/api/v1/orders?open=true': OPEN_ORDERS,
    '/api/v1/bookings?active=true': [],
    '/api/v1/scooters?available=true&orderId=7': AVAILABLE_SCOOTERS,
  })
  await logInAs(page, 'COURIER')
  await page.goto('/available-scooters')
  await page.getByLabel('Delivery order').selectOption('7')
  await page.getByRole('button', { name: 'Search' }).click()
}

test('whenTheBatteryIsMedium_thenTheBarIsAmberAndLowBatteryStaysRed', async ({ page }) => {
  await searchAvailableScooters(page)
  const cards = page.getByRole('list', { name: 'Available scooters' }).getByRole('listitem')
  const barFor = (code) => cards.filter({ hasText: code }).locator('.battery-fill')
  await expect(barFor('AV-08')).toHaveCSS('background-color', 'rgb(138, 90, 0)')
  await expect(barFor('AV-03')).toHaveCSS('background-color', 'rgb(161, 37, 50)')
})

test('whenACourierSearchesOnMobile_thenBothActionsHaveRoomForTouch', async ({ page }) => {
  await searchAvailableScooters(page)
  const actions = page.getByRole('list', { name: 'Available scooters' }).getByRole('button')
  await expect(actions).toHaveCount(6)
  for (const action of await actions.all()) {
    expect((await action.boundingBox()).height).toBeGreaterThanOrEqual(44)
  }
  await expectPageToFit(page)
})

test('whenChargesExceedPhoneWidth_thenTheTableScrollsWithinThePageByKeyboard', async ({ page }) => {
  await stubApi(page, { '/api/v1/charges': CHARGES })
  await logInAs(page, 'CHAIN_MANAGER')
  await page.goto('/charges')
  await expect(page.getByRole('table')).toBeVisible()
  await expectPageToFit(page)
  const region = page.getByRole('region', { name: 'Charges' })
  await region.focus()
  await page.keyboard.press('ArrowRight')
  await expect.poll(() => region.evaluate((element) => element.scrollLeft)).toBeGreaterThan(0)
})

test('whenLoginFailsOnMobile_thenTheMessageAndFormFitTheScreen', async ({ page }) => {
  await stubApi(page)
  await page.goto('/login')
  await page.getByRole('button', { name: 'Log in' }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  await expectPageToFit(page)
})

test('whenRegisteringAScooter_thenOnlyItsOwnMenuEntryIsCurrent', async ({ page }) => {
  await stubApi(page, { '/api/v1/stores': [] })
  await logInAs(page, 'OPERATOR')
  await page.goto('/scooters/new')
  const current = page.getByRole('navigation').locator('[aria-current="page"]')
  await expect(current).toHaveCount(1)
  await expect(current).toHaveAccessibleName('Register scooter')
  await expectPageToFit(page)
})
