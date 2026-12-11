import { expect, test } from '@playwright/test'
import { logInAs } from './accounts'

// HE-29 and HE-30: the operator registers a scooter at a store, and activates it.
test.describe('Register and activate a scooter (HE-29, HE-30)', () => {
  test('when the operator registers a scooter and activates it, then it is available', async ({ page }) => {
    // A new code on every run: the stack keeps its data between runs.
    const code = `E2E-${Date.now().toString(36).toUpperCase()}`
    await logInAs(page, 'OPERATOR')

    await page.goto('/scooters/new')
    await page.getByLabel('Code').fill(code)
    await page.getByLabel('Type').selectOption('STANDARD')
    await page.getByLabel('Store').selectOption({ label: 'Aveiro' })
    await page.getByRole('button', { name: 'Register' }).click()

    const registered = page.getByTestId('registered-scooter')
    await expect(registered).toContainText(code)
    await expect(registered.getByTestId('scooter-state')).toHaveAttribute('data-state', 'INACTIVE')

    await page.goto('/scooters')
    await page.getByLabel('Scooter code').fill(code)
    await page.getByTestId('find-submit').click()
    await expect(page.getByTestId('scooter')).toContainText(code)
    await page.getByTestId('scooter-activate').click()

    await expect(page.getByTestId('scooter-notice')).toBeVisible()
    await expect(page.getByTestId('scooter').getByTestId('scooter-state')).toHaveAttribute('data-state', 'AVAILABLE')
    await expect(page.getByTestId('scooter-activate')).toBeDisabled()
  })
})
