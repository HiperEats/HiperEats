import { expect, test } from '@playwright/test'
import { MY_TRIPS, logInAs, stubApi } from './api'

test('whenTheEmailIsLong_thenTheSidebarKeepsOneLineAndExposesTheFullAddress', async ({ page }) => {
  const email = 'courier1.aveiro@demo.hipereats.test'
  await stubApi(page)
  await logInAs(page, 'COURIER', email)
  await page.goto('/available-scooters')
  const address = page.getByTestId('current-user').getByText(email)
  await expect(address).toBeVisible()
  expect(await address.getAttribute('title')).toBe(email)
  await expect(address).toHaveCSS('white-space', 'nowrap')
  await expect(address).toHaveCSS('text-overflow', 'ellipsis')
})

test('whenTripsAreShown_thenCardsFillTheContentAreaAndFitOnMobile', async ({ page }) => {
  await stubApi(page, { '/api/v1/bookings': MY_TRIPS })
  await logInAs(page, 'COURIER')
  await page.goto('/my-trips')
  const cards = page.getByRole('list', { name: 'My trips' }).getByRole('listitem')
  await expect(cards).toHaveCount(MY_TRIPS.length)
  for (const width of [1440, 320]) {
    await page.setViewportSize({ width, height: 900 })
    await page.evaluate(() => document.fonts.ready)
    const heading = page.getByRole('heading', { name: 'My trips' })
    expect((await cards.first().boundingBox()).width).toBeCloseTo((await heading.boundingBox()).width, 0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  }
})
