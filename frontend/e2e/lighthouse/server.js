import { readFile } from 'node:fs/promises'
import { preview } from 'vite'
import { ACCOUNTS, OPEN_ORDERS, OPEN_TICKETS, STORES } from '../accessibility/api.js'

// The web UI as Lighthouse CI opens it (HE-1426): the production build in dist/, served by
// "vite preview", with the API answered here with the synthetic data of the accessibility checks
// (HE-479), so it needs neither the backend nor Docker.
//
// Lighthouse opens every page in a new tab, and the session of the web UI lives in the tab
// (sessionStorage). So "?role=OPERATOR" in the address makes this server add to the page a script
// that logs in with that role before the app starts. Only this server does it, never the app.

const PORT = 4174

const ANSWERS = {
  '/api/status': { status: 'UP' },
  '/api/v1/users': ACCOUNTS,
  '/api/v1/stores': STORES,
  '/api/v1/maintenance-tickets': OPEN_TICKETS,
  '/api/v1/orders?open=true': OPEN_ORDERS,
  '/api/v1/bookings?active=true': [],
}

/**
 * The script that logs in with this role. If the app shows the log-in page all the same, it writes an
 * error to the console, which fails the check: otherwise Lighthouse would measure the wrong page.
 */
function logInScript(role) {
  const session = JSON.stringify({
    accessToken: `token-of-${role}`,
    expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    email: 'user@example.test',
    role,
  })
  return `<script>
    sessionStorage.setItem('hipereats.session', ${JSON.stringify(session)})
    addEventListener('load', () => setTimeout(() => {
      if (location.pathname === '/login') console.error('Lighthouse CI: the page of ${role} asked to log in')
    }, 500))
  </script>`
}

function answerApi(request, response, next) {
  if (!request.url.startsWith('/api/')) {
    return next()
  }
  const answer = ANSWERS[request.url]
  response.statusCode = answer ? 200 : 404
  response.setHeader('Content-Type', 'application/json')
  response.end(JSON.stringify(answer ?? { title: 'Not Found', status: 404 }))
}

async function servePageOfRole(request, response, next) {
  const role = new URL(request.url, 'http://localhost').searchParams.get('role')
  // Only the name of a role: the value goes into the page.
  if (!/^[A-Z_]+$/.test(role ?? '')) {
    return next()
  }
  const html = await readFile(new URL('../../dist/index.html', import.meta.url), 'utf8')
  response.setHeader('Content-Type', 'text/html')
  response.end(html.replace('<head>', `<head>${logInScript(role)}`))
}

await preview({
  preview: { port: PORT, strictPort: true },
  plugins: [
    {
      name: 'lighthouse-pages',
      configurePreviewServer(server) {
        server.middlewares.use(answerApi)
        server.middlewares.use(servePageOfRole)
      },
    },
  ],
})
// lighthouserc.cjs waits for this line.
console.log('Lighthouse pages ready')
