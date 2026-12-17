const { chromium } = require('@playwright/test')

// Lighthouse CI (HE-1426): performance and best practices of the log-in page and of the page each
// role lands on after logging in (HOME in src/roles.js). Accessibility is checked by axe on every
// page (HE-479). "npm run lighthouse" needs the production build in dist/; e2e/lighthouse/server.js
// serves it and answers the API.

const HOST = 'http://localhost:4174'

module.exports = {
  ci: {
    collect: {
      startServerCommand: 'node e2e/lighthouse/server.js',
      startServerReadyPattern: 'Lighthouse pages ready',
      url: [
        `${HOST}/login`,
        `${HOST}/available-scooters?role=COURIER`,
        `${HOST}/tickets?role=TECHNICIAN`,
        `${HOST}/scooters?role=OPERATOR`,
        `${HOST}/reports?role=CHAIN_MANAGER`,
        `${HOST}/accounts?role=ADMIN`,
      ],
      // The performance score varies between runs: the assertions below use the median of three.
      numberOfRuns: 3,
      // The Chromium of Playwright, the same one as the accessibility checks.
      chromePath: chromium.executablePath(),
      settings: {
        // The default device of Lighthouse: a mid-range phone on a slow 4G network. The browser really
        // slows down the network and the CPU ("devtools"): the default, an estimate ("simulate"), gave
        // this app the same score with three times more JavaScript to download.
        throttlingMethod: 'devtools',
        onlyCategories: ['performance', 'best-practices'],
        // The GitHub runners do not let this Chromium use its sandbox; it only opens our own pages.
        chromeFlags: '--headless=new --no-sandbox',
      },
    },
    assert: {
      assertions: {
        'categories:performance': ['error', { minScore: 0.9, aggregationMethod: 'median' }],
        'categories:best-practices': ['error', { minScore: 0.9, aggregationMethod: 'median' }],
        // A failed API call or an error of the app: the page measured is not the one a user sees.
        'errors-in-console': ['error', { minScore: 1, aggregationMethod: 'pessimistic' }],
      },
    },
    // The HTML and JSON report of every run, and manifest.json with the scores, kept by CI as evidence.
    upload: { target: 'filesystem', outputDir: './lighthouse-report' },
  },
}
