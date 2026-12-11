import { expect } from '@playwright/test'

// The demo accounts of db/demo (HE-477), whose password is DEMO_PASSWORD, and the first admin
// (FIRST_ADMIN_EMAIL, FIRST_ADMIN_PASSWORD). The tests read them from the environment, as the stack
// does: never written here.

function required(name) {
  const value = process.env[name]
  if (!value) {
    throw new Error(`Set ${name}: the same value as in the .env of the stack (e2e/core/README.md)`)
  }
  return value
}

/** The account of each role, with the page it lands on after logging in. */
export function accountOf(role) {
  const demo = (email) => ({ email, password: required('DEMO_PASSWORD') })
  switch (role) {
    case 'ADMIN':
      return { email: required('FIRST_ADMIN_EMAIL'), password: required('FIRST_ADMIN_PASSWORD'), home: 'Accounts' }
    case 'OPERATOR':
      return { ...demo('operator@demo.hipereats.test'), home: 'Scooters' }
    case 'CHAIN_MANAGER':
      return { ...demo('manager@demo.hipereats.test'), home: 'Reports' }
    case 'TECHNICIAN':
      return { ...demo('technician.aveiro@demo.hipereats.test'), home: 'Tickets' }
    case 'COURIER':
      return { ...demo('courier1.aveiro@demo.hipereats.test'), home: 'Available scooters' }
    default:
      throw new Error(`No demo account for ${role}`)
  }
}

/** Logs in through the log-in page, as a person would, and waits for the home page of the role. */
export async function logInAs(page, role) {
  const account = accountOf(role)
  await page.goto('/login')
  await page.getByLabel('Email').fill(account.email)
  await page.getByLabel('Password').fill(account.password)
  await page.getByRole('button', { name: 'Log in' }).click()
  await expect(page.getByRole('heading', { level: 2, name: account.home })).toBeVisible()
}
