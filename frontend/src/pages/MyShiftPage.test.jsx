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
    await openMyShift(json(200, {
      onShift: false,
      shifts: [
        { startsAt: '2026-07-15T10:00:00Z', endsAt: '2026-07-15T14:00:00Z' },
        { startsAt: '2026-07-15T18:00:00+01:00', endsAt: '2026-07-15T22:00:00+01:00' },
      ],
    }))

    const list = await screen.findByRole('list', { name: 'Shifts today' })
    expect(within(list).getAllByRole('listitem').map((item) => item.textContent))
      .toEqual(['11:00–15:00', '18:00–22:00'])
  })

  it('when the courier has no shift today, says so', async () => {
    await openMyShift(json(200, { onShift: false, shifts: [] }))

    expect(await screen.findByText('You have no shift today.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Shifts today' })).not.toBeInTheDocument()
  })

  it('when the courier is on shift now, says so', async () => {
    await openMyShift(json(200, {
      onShift: true,
      shifts: [{ startsAt: '2026-12-03T18:00:00Z', endsAt: '2026-12-03T22:00:00Z' }],
    }))

    expect(await screen.findByRole('status')).toHaveTextContent('You are on shift now.')
  })

  it('when the courier has a shift but is not on it now, says so', async () => {
    await openMyShift(json(200, {
      onShift: false,
      shifts: [{ startsAt: '2026-12-03T18:00:00Z', endsAt: '2026-12-03T22:00:00Z' }],
    }))

    expect(await screen.findByRole('status')).toHaveTextContent('You are not on shift now.')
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
    await openMyShift(json(200, { onShift: false, shifts: [] }))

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
