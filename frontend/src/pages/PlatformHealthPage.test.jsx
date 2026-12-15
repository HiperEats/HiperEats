import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

const HEALTH = {
  components: [
    { name: 'backend', up: true },
    { name: 'database', up: true },
    { name: 'mqtt-broker', up: false },
    { name: 'simulator', up: true },
  ],
  accountsByRole: { COURIER: 12, TECHNICIAN: 3, OPERATOR: 2, CHAIN_MANAGER: 0, ADMIN: 1 },
}

function rowOf(name) {
  return screen.getByRole('row', { name: new RegExp(name) })
}

async function openPlatformHealth(responses = {}) {
  stubApi({ '/api/v1/admin/platform-health': json(200, HEALTH), ...responses })
  loggedInAs('ADMIN')
  renderAt('/platform-health')
  await screen.findByRole('row', { name: /database/i })
}

describe('PlatformHealthPage (HE-486)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when it opens, shows each component of the platform as up or down', async () => {
    await openPlatformHealth()

    expect(within(rowOf('Backend')).getByText('Up')).toBeInTheDocument()
    expect(within(rowOf('Database')).getByText('Up')).toBeInTheDocument()
    expect(within(rowOf('Simulator')).getByText('Up')).toBeInTheDocument()
  })

  it('a component that is down is shown as down', async () => {
    await openPlatformHealth()

    expect(within(rowOf('MQTT broker')).getByText('Down')).toBeInTheDocument()
  })

  it('each table has a name, so that a screen reader says what it lists', async () => {
    await openPlatformHealth()

    expect(screen.getByRole('table', { name: 'Components' })).toBeInTheDocument()
    expect(screen.getByRole('table', { name: 'Accounts by role' })).toBeInTheDocument()
  })

  it('shows the number of accounts of each role, zero included', async () => {
    await openPlatformHealth()

    expect(within(rowOf('Courier')).getByText('12')).toBeInTheDocument()
    expect(within(rowOf('Technician')).getByText('3')).toBeInTheDocument()
    expect(within(rowOf('Chain manager')).getByText('0')).toBeInTheDocument()
    expect(within(rowOf('Admin')).getByText('1')).toBeInTheDocument()
  })

  it('when the health cannot be loaded, says so instead of showing components', async () => {
    stubApi({ '/api/v1/admin/platform-health': json(500, {}) })
    loggedInAs('ADMIN')

    renderAt('/platform-health')

    expect(await screen.findByText('The platform health could not be loaded. Try again.')).toBeInTheDocument()
    expect(screen.queryByRole('row', { name: /database/i })).not.toBeInTheDocument()
  })

  it('a courier does not see the page', async () => {
    stubApi({ '/api/v1/admin/platform-health': json(200, HEALTH) })
    loggedInAs('COURIER')

    renderAt('/platform-health')

    expect(await screen.findByTestId('forbidden')).toBeInTheDocument()
    expect(screen.queryByRole('row', { name: /database/i })).not.toBeInTheDocument()
  })
})
