import { defineConfig, devices } from '@playwright/test'

// Browser tests of the web UI with Playwright. The accessibility checks (HE-479) open the built app
// with "vite preview" and answer the API calls in the browser with synthetic data (e2e/api.js), so
// they need neither the backend nor Docker and run on every pull request. The end-to-end tests of
// the whole stack (HE-476) will add their own project here.
export default defineConfig({
  testDir: './e2e',
  forbidOnly: !!process.env.CI,
  retries: 0,
  // list in the terminal; the HTML report, with the axe results of each page attached, is kept by
  // CI as the evidence of the checks (artifact "accessibility-report").
  reporter: [['list'], ['html', { open: 'never', outputFolder: 'playwright-report' }]],
  use: {
    baseURL: 'http://localhost:4173',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: 'npm run build && npm run preview -- --port 4173 --strictPort',
    url: 'http://localhost:4173',
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
})
