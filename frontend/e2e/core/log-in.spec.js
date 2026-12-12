import { expect, test } from '@playwright/test'
import { accountOf, logInAs } from './accounts'

// HE-28: log in with a real Keycloak token; each role lands on its own home page (HE-184).
test.describe('Log in (HE-28)', () => {
  for (const role of ['ADMIN', 'OPERATOR', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER']) {
    test(`when the ${role.toLowerCase()} logs in, then their home page opens`, async ({ page }) => {
      await logInAs(page, role)

      await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible()
    })
  }

  test('when the password is wrong, then the log-in is refused', async ({ page }) => {
    await page.goto('/login')
    await page.getByLabel('Email').fill(accountOf('OPERATOR').email)
    await page.getByLabel('Password').fill('not-the-password')
    await page.getByRole('button', { name: 'Log in' }).click()

    await expect(page.getByRole('alert')).toBeVisible()
    await expect(page).toHaveURL(/\/login$/)
  })
})
