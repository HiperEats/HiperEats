import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

const MY_SHIFT = '/api/v1/couriers/me/shift'

/** The courier opens the page with this answer of the API. */
async function openMyShift(answer) {
  stubApi({ [MY_SHIFT]: answer })
  loggedInAs('COURIER')
  renderAt('/my-shift')
  await screen.findByRole('heading', { name: 'My shift' })
}

describe('MyShiftPage (HE-214)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when the courier has shifts today, lists each with its start and end in Lisbon time', async () => {
    // Summer: Lisbon is UTC+1, so 10:00 UTC is 11:00 in Lisbon.
    await openMyShift(
      json(200, {
        date: '2026-07-15',
        onShift: false,
        shifts: [
          { startsAt: '2026-07-15T10:00:00Z', endsAt: '2026-07-15T14:00:00Z', status: 'UPCOMING' },
          { startsAt: '2026-07-15T18:00:00+01:00', endsAt: '2026-07-15T22:00:00+01:00', status: 'UPCOMING' },
        ],
      }),
    )

    const list = await screen.findByRole('list', { name: 'Shifts today' })
    expect(
      within(list)
        .getAllByTestId('shift-time')
        .map((time) => time.textContent),
    ).toEqual(['11:00–15:00', '18:00–22:00'])
  })

  it("shows today's date, the one the API gives, whatever the time zone of the browser", async () => {
    // The tests run in America/New_York: reading "2026-12-03" as a moment there would give 2 December.
    await openMyShift(json(200, { date: '2026-12-03', onShift: false, shifts: [] }))

    expect(await screen.findByText('Thursday, 3 December')).toBeInTheDocument()
  })

  it('when the courier has no shift today, says so', async () => {
    await openMyShift(json(200, { date: '2026-12-03', onShift: false, shifts: [] }))

    expect(await screen.findByText('You have no shift today.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Shifts today' })).not.toBeInTheDocument()
  })

  it('when the courier is on shift now, says so and marks the shift in progress as now', async () => {
    await openMyShift(
      json(200, {
        date: '2026-12-03',
        onShift: true,
        shifts: [
          { startsAt: '2026-12-03T11:00:00Z', endsAt: '2026-12-03T15:00:00Z', status: 'CURRENT' },
          { startsAt: '2026-12-03T18:00:00Z', endsAt: '2026-12-03T22:00:00Z', status: 'UPCOMING' },
        ],
      }),
    )

    expect(await screen.findByRole('status')).toHaveTextContent('On shift now')
    const [current, upcoming] = within(screen.getByRole('list', { name: 'Shifts today' })).getAllByRole('listitem')
    expect(within(current).getByText('Now')).toBeInTheDocument()
    expect(within(upcoming).queryByText('Now')).not.toBeInTheDocument()
    expect(screen.queryByText(/Next shift/)).not.toBeInTheDocument()
  })

  it('when the courier is between two shifts, says when the next one starts and marks the first as over', async () => {
    await openMyShift(
      json(200, {
        date: '2026-12-03',
        onShift: false,
        shifts: [
          { startsAt: '2026-12-03T11:00:00Z', endsAt: '2026-12-03T15:00:00Z', status: 'PAST' },
          { startsAt: '2026-12-03T18:00:00Z', endsAt: '2026-12-03T22:00:00Z', status: 'UPCOMING' },
        ],
      }),
    )

    expect(await screen.findByRole('status')).toHaveTextContent('Off shift')
    expect(screen.getByText('Next shift at 18:00')).toBeInTheDocument()
    const [past] = within(screen.getByRole('list', { name: 'Shifts today' })).getAllByRole('listitem')
    expect(within(past).getByText('Over')).toBeInTheDocument()
  })

  it("when all of today's shifts are over, says so", async () => {
    await openMyShift(
      json(200, {
        date: '2026-12-03',
        onShift: false,
        shifts: [{ startsAt: '2026-12-03T18:00:00Z', endsAt: '2026-12-03T22:00:00Z', status: 'PAST' }],
      }),
    )

    expect(await screen.findByRole('status')).toHaveTextContent('Off shift')
    expect(screen.getByText("Today's shifts are over.")).toBeInTheDocument()
    expect(screen.queryByText(/Next shift/)).not.toBeInTheDocument()
  })

  it('when the shift cannot be loaded, says so', async () => {
    await openMyShift(json(500, { status: 500 }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Your shift could not be loaded. Try again.')
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ [MY_SHIFT]: json(401, { status: 401 }) })
    loggedInAs('COURIER')
    renderAt('/my-shift')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it('when the page opens, calls the API with the token of the courier', async () => {
    await openMyShift(json(200, { date: '2026-12-03', onShift: false, shifts: [] }))

    const [, request] = fetch.mock.calls.find(([url]) => url === MY_SHIFT)
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-COURIER')
  })

  it('when another role opens the page, shows the forbidden page and does not call the API', () => {
    stubApi()
    loggedInAs('OPERATOR')
    renderAt('/my-shift')

    expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalledWith(MY_SHIFT, expect.anything())
  })
})
