import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The business KPIs of each store in a period (HE-484): GET /api/v1/reports/usage?from=...&to=..., seen by the
// chain manager and the admin.

const NOVEMBER = '/api/v1/reports/usage?from=2026-11-01&to=2026-11-30'

const AVEIRO = {
  storeId: 1,
  storeName: 'Aveiro',
  from: '2026-11-01',
  to: '2026-11-30',
  uses: 45,
  usesPerDay: 1.5,
  utilizationPercent: 3.13,
  slaCompliancePercent: 87.5,
  averageTimeToRepairMinutes: 95,
}
const ILHAVO = {
  ...AVEIRO,
  storeId: 2,
  storeName: 'Ílhavo',
  uses: 0,
  usesPerDay: 0,
  utilizationPercent: 0,
  slaCompliancePercent: null,
  averageTimeToRepairMinutes: 0,
}

/** Opens the page with this role, asks for November and returns once the request is answered. */
async function askForNovember(role, answer) {
  stubApi({ [NOVEMBER]: answer })
  loggedInAs(role)
  renderAt('/reports')
  fireEvent.change(await screen.findByLabelText('From'), { target: { value: '2026-11-01' } })
  fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-11-30' } })
  fireEvent.click(screen.getByRole('button', { name: 'Show KPIs' }))
}

describe('Reports page', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it.each(['COURIER', 'TECHNICIAN', 'OPERATOR'])(
      'when a user with role %s opens it, shows the forbidden page',
      (role) => {
        stubApi()
        loggedInAs(role)
        renderAt('/reports')

        expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      },
    )
  })

  it.each(['CHAIN_MANAGER', 'ADMIN'])(
    'when %s asks for a period, lists the KPIs of each store, read with the token',
    async (role) => {
      await askForNovember(role, json(200, [AVEIRO, ILHAVO]))

      const aveiro = await screen.findByTestId('kpis-1')
      expect(within(aveiro).getByRole('rowheader', { name: 'Aveiro' })).toBeInTheDocument()
      expect(within(aveiro).getByText('45')).toBeInTheDocument()
      expect(within(aveiro).getByText('1.50')).toBeInTheDocument()
      expect(within(aveiro).getByText('3.13 %')).toBeInTheDocument()
      expect(within(aveiro).getByText('87.50 %')).toBeInTheDocument()
      expect(within(aveiro).getByText('95 min')).toBeInTheDocument()

      const [, request] = fetch.mock.calls.find(([url]) => url === NOVEMBER)
      expect(request.headers.get('Authorization')).toBe(`Bearer token-of-${role}`)
    },
  )

  it('when the dates change after the KPIs are shown, the table still names the period it shows', async () => {
    await askForNovember('CHAIN_MANAGER', json(200, [AVEIRO]))
    await screen.findByTestId('kpis-1')

    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-10-01' } })

    expect(screen.getByRole('table', { name: 'Business KPIs from 2026-11-01 to 2026-11-30' })).toBeInTheDocument()
  })

  it('when a store has no data in the period, shows its KPIs as zero and no SLA compliance', async () => {
    await askForNovember('CHAIN_MANAGER', json(200, [ILHAVO]))

    const ilhavo = await screen.findByTestId('kpis-2')
    expect(within(ilhavo).getByText('0.00')).toBeInTheDocument()
    expect(within(ilhavo).getByText('0.00 %')).toBeInTheDocument()
    expect(within(ilhavo).getByRole('cell', { name: 'no tickets due' })).toHaveTextContent('—')
    expect(within(ilhavo).getByText('0 min')).toBeInTheDocument()
  })

  it('when there are no stores, says so', async () => {
    await askForNovember('CHAIN_MANAGER', json(200, []))

    expect(await screen.findByText('There are no stores.')).toBeInTheDocument()
  })

  it('when the backend refuses the period, shows its reason', async () => {
    await askForNovember(
      'CHAIN_MANAGER',
      json(400, { detail: 'The period ends (2026-11-30) before it starts (2026-12-01)' }),
    )

    expect(await screen.findByRole('alert')).toHaveTextContent('before it starts')
  })

  it('when the KPIs cannot be read, says so', async () => {
    stubApi({ [NOVEMBER]: () => Promise.reject(new Error('offline')) })
    loggedInAs('CHAIN_MANAGER')
    renderAt('/reports')
    fireEvent.change(await screen.findByLabelText('From'), { target: { value: '2026-11-01' } })
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-11-30' } })
    fireEvent.click(screen.getByRole('button', { name: 'Show KPIs' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The KPIs could not be read. Try again.')
  })

  it('when it opens, proposes the current month up to today in Lisbon, whatever the zone of the browser', async () => {
    // 31 Jul 23:30 in the browser (New York, the zone of the tests) is already 1 Aug 04:30 in Lisbon
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-08-01T03:30:00Z'))
    stubApi()
    loggedInAs('CHAIN_MANAGER')
    renderAt('/reports')

    expect(await screen.findByLabelText('From')).toHaveValue('2026-08-01')
    expect(screen.getByLabelText('To')).toHaveValue('2026-08-01')
  })
})
