import { defineConfig, devices } from '@playwright/test'

// Browser tests of the web UI with Playwright. The accessibility checks (HE-479, project
// "accessibility") open the built app with "vite preview" and answer the API calls in the browser
// with synthetic data (e2e/api.js), so they need neither the backend nor Docker and run on every pull
// request: "npm run test:a11y" runs only this project. The end-to-end tests of the whole stack
// (HE-476) will add their own project, which does not run on every build.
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
  projects: [{ name: 'accessibility', testMatch: 'accessibility.spec.js', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    // CI has just built dist/ in its Build step: there it only serves it. Locally it builds first,
    // and never reuses a server already on the port, which could serve an old build.
    command: process.env.CI
      ? 'npm run preview -- --port 4173 --strictPort'
      : 'npm run build && npm run preview -- --port 4173 --strictPort',
    url: 'http://localhost:4173',
    reuseExistingServer: false,
    timeout: 120_000,
  },
})
