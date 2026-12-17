import { defineConfig, devices } from '@playwright/test'

// Browser tests of the web UI with Playwright. The accessibility checks (HE-479, project
// "accessibility") open the built app with "vite preview" and answer the API calls in the browser
// with synthetic data (e2e/accessibility/api.js), so they need neither the backend nor Docker and run
// on every pull request: "npm run test:a11y" runs only this project. The visual regression tests
// (HE-1428, project "visual") open the same pages with the same synthetic data and compare a
// screenshot of each with its reference: "npm run test:visual" runs them. The end-to-end tests of the whole
// stack (HE-476, e2e/core), which do not run on every build, have their own configuration
// (playwright.e2e.config.js) and never run here.
export default defineConfig({
  forbidOnly: !!process.env.CI,
  retries: 0,
  // list in the terminal; the HTML report, with the axe results of each page attached, is kept by
  // CI as the evidence of the checks (artifact "accessibility-report").
  reporter: [['list'], ['html', { open: 'never', outputFolder: 'playwright-report' }]],
  use: {
    baseURL: 'http://localhost:4173',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'accessibility', testDir: './e2e/accessibility', use: { ...devices['Desktop Chrome'] } },
    {
      name: 'visual',
      testDir: './e2e/visual',
      // One reference for each screenshot, made on Linux like CI (the name has no platform), with the
      // language and time zone of the users, so that dates look the same on every machine. The date
      // fields of the browser follow the language of its system, not the locale of the page: LC_ALL.
      snapshotPathTemplate: '{testDir}/{testFileName}-snapshots/{arg}{ext}',
      // A few characters missing from the fonts of the app (for example "≤") are drawn with a font of
      // the system, which differs a little between machines: up to 200 pixels may differ. A real
      // change of the look (a colour, a size, a moved element) changes far more.
      expect: { toHaveScreenshot: { maxDiffPixels: 200 } },
      use: {
        ...devices['Desktop Chrome'],
        locale: 'en-GB',
        timezoneId: 'Europe/Lisbon',
        launchOptions: { env: { ...process.env, LC_ALL: 'en_GB.UTF-8' } },
      },
    },
  ],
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
