import { defineConfig, devices } from '@playwright/test'

// End-to-end tests of the core use cases (HE-476) against the whole stack: the web UI, the backend,
// PostgreSQL, Keycloak and the fleet simulator of Docker Compose, with the demo data. They do not run
// on every build: the workflow "E2E" (.github/workflows/e2e.yml) runs them by hand and every day, and
// locally "npm run test:e2e" runs them against a stack already started (docs in e2e/core/README.md).
// Nothing is stubbed here, unlike the accessibility checks (playwright.config.js).
export default defineConfig({
  testDir: './e2e/core',
  forbidOnly: !!process.env.CI,
  retries: 0,
  // One test at a time: they share the demo accounts and scooters of one stack.
  workers: 1,
  fullyParallel: false,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  reporter: [['list'], ['html', { open: 'never', outputFolder: 'playwright-report-e2e' }]],
  use: {
    baseURL: process.env.E2E_BASE_URL || 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'e2e', use: { ...devices['Desktop Chrome'] } }],
})
