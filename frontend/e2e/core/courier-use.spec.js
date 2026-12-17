import { expect, test } from '@playwright/test'
import { logInAs } from './accounts'

// HE-31, HE-32, HE-34 and HE-215: the courier chooses a delivery order of the simulated order generator,
// finds an available scooter for it, starts a use (the platform unlocks it and the simulator rides the
// delivery), and ends it once the simulator has locked it back at the store (BR12). The E2E stack runs
// the simulator fast and makes it send an order every few seconds (docker-compose.e2e.yml); the courier
// needs a shift now (BR3), which the workflow loads (e2e/core/README.md).

/** An order within 2 km, which a standard scooter serves too (BR14): "Rua ..., Aveiro (1.23 km)". */
const NEAR_ORDER = /\((0|1)\.\d\d km\)$/
test.describe('Courier use of a scooter (HE-31, HE-32, HE-34)', () => {
  test('when the courier starts a use and the scooter is back at the store, then the use ends', async ({ page }) => {
    await logInAs(page, 'COURIER')

    // A use left by an earlier run, locally, would refuse a new one (BR4).
    await page.goto('/my-use')
    await expect(page.getByTestId('no-use')).toBeVisible()

    await page.goto('/available-scooters')
    // The simulator sends the orders and reports the battery of each scooter a few seconds after it
    // starts (BR1): until then, the orders are loaded again.
    await expect(async () => {
      await page.getByRole('button', { name: 'Refresh orders' }).click()
      const order = await page
        .getByRole('option', { name: NEAR_ORDER })
        .first()
        .getAttribute('value', { timeout: 2_000 })
      await page.getByLabel('Delivery order').selectOption(order)
      await page.getByRole('button', { name: 'Search' }).click()
      await expect(page.getByRole('list', { name: 'Available scooters' })).toBeVisible({ timeout: 2_000 })
    }).toPass({ timeout: 60_000 })

    const start = page.getByRole('button', { name: /^Start use of / }).first()
    const code = (await start.getAttribute('aria-label')).replace('Start use of ', '')
    await start.click()
    await expect(page.getByTestId('use-started')).toContainText(`Use of ${code} started`)

    await page.goto('/my-use')
    await expect(page.getByTestId('use-scooter')).toHaveText(code)

    // While the scooter rides it is unlocked, and the platform refuses the end (BR12); once the
    // simulator has locked it back at the store, the end is accepted.
    await expect(async () => {
      await page.getByRole('button', { name: 'End use' }).click()
      await expect(page.getByTestId('use-ended')).toBeVisible({ timeout: 2_000 })
    }).toPass({ timeout: 90_000 })

    await expect(page.getByTestId('use-ended')).toContainText(`Use of ${code} ended`)
    await expect(page.getByTestId('overtime-charge')).toContainText('No overtime charged.')
  })
})
