import { act, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-63: the scooters whose unlock command stayed unacknowledged, the longest waiting first. */
const UNLOCK_PENDING = '/api/v1/scooters?unlockPending=true'

// Winter: Lisbon is UTC+0, so 19:40 UTC is 19:40 in Lisbon.
const AV01 = { scooterCode: 'AV-01', storeId: 1, storeName: 'Aveiro', firstSentAt: '2026-12-14T19:40:00Z' }
const IL02 = { scooterCode: 'IL-02', storeId: 2, storeName: 'Ílhavo', firstSentAt: '2026-12-14T19:45:30Z' }

async function openPage(response, role = 'OPERATOR') {
  stubApi({ [UNLOCK_PENDING]: response })
  loggedInAs(role)
  renderAt('/unlock-commands')
  await screen.findByRole('heading', { name: 'Unlock commands' })
}

async function listed() {
  return within(await screen.findByRole('list', { name: 'Unlock commands' })).getAllByRole('listitem')
}

describe('UnlockCommandsPage (HE-63)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it.each(['OPERATOR', 'TECHNICIAN'])(
    'when %s opens it, lists the scooters in the order of the API, the longest waiting first (BR12)',
    async (role) => {
      await openPage(json(200, [AV01, IL02]), role)

      const codes = (await listed()).map((item) => within(item).getByTestId('unlock-scooter').textContent)
      expect(codes).toEqual(['AV-01', 'IL-02'])
    },
  )

  it('shows the store of each scooter', async () => {
    await openPage(json(200, [AV01, IL02]))

    const [aveiro, ilhavo] = await listed()
    expect(within(aveiro).getByText('Aveiro')).toBeInTheDocument()
    expect(within(ilhavo).getByText('Ílhavo')).toBeInTheDocument()
  })

  it.each([
    { season: 'winter (Lisbon is UTC)', firstSentAt: '2026-12-14T19:40:00Z', shown: '14 Dec, 19:40:00' },
    { season: 'summer (Lisbon is UTC+1)', firstSentAt: '2026-07-14T18:40:00Z', shown: '14 Jul, 19:40:00' },
  ])('when the command was first sent in $season, shows that time in Lisbon time', async ({ firstSentAt, shown }) => {
    await openPage(json(200, [{ ...AV01, firstSentAt }]))

    const [item] = await listed()
    expect(within(item).getByTestId('unlock-first-sent')).toHaveTextContent(shown)
  })

  it('when there is no unacknowledged command, says so', async () => {
    await openPage(json(200, []))

    expect(await screen.findByText('Every unlock command was acknowledged.')).toBeInTheDocument()
  })

  it('when the list cannot be loaded, says so', async () => {
    await openPage(json(500, { status: 500 }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The unlock commands could not be loaded. Try again.')
  })

  it('when the page stays open, reads the list again every 15 s, so that an acknowledged command leaves it', async () => {
    vi.useFakeTimers()
    let answer = json(200, [AV01])
    stubApi({ [UNLOCK_PENDING]: () => answer })
    loggedInAs('OPERATOR')
    renderAt('/unlock-commands')
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('unlock-scooter')).toHaveTextContent('AV-01')

    answer = json(200, [])
    await act(() => vi.advanceTimersByTimeAsync(15_000))

    expect(screen.queryByTestId('unlock-scooter')).not.toBeInTheDocument()
    expect(screen.getByText('Every unlock command was acknowledged.')).toBeInTheDocument()
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ [UNLOCK_PENDING]: json(401, { status: 401 }) })
    loggedInAs('OPERATOR')
    renderAt('/unlock-commands')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it.each(['COURIER', 'CHAIN_MANAGER', 'ADMIN'])(
    'when %s opens it, shows the forbidden page and does not call the API',
    (role) => {
      stubApi()
      loggedInAs(role)
      renderAt('/unlock-commands')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(fetch).not.toHaveBeenCalledWith(UNLOCK_PENDING, expect.anything())
    },
  )
})
