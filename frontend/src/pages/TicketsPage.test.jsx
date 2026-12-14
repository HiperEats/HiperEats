import { act, fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { loadSession } from '../auth/session'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

/** The API of HE-62: the open tickets, the earliest deadline first. */
const TICKETS = '/api/v1/maintenance-tickets'

// Winter: Lisbon is UTC+0, so 14:00 UTC is 14:00 in Lisbon.
const BREACHED = {
  id: 1,
  scooterCode: 'AV-02',
  storeName: 'Aveiro',
  reason: 'FAULT',
  faultCode: 'BRAKE',
  description: null,
  status: 'ASSIGNED',
  openedAt: '2026-12-10T11:00:00Z',
  dueAt: '2026-12-10T13:30:00Z',
  slaStatus: 'BREACHED',
  technicianId: 8,
  technicianName: 'Tiago',
}

const AT_RISK = {
  ...BREACHED,
  id: 2,
  scooterCode: 'IL-01',
  storeName: 'Ílhavo',
  reason: 'OPERATOR_REPORT',
  faultCode: null,
  description: 'Brake lever is loose',
  status: 'OPEN',
  dueAt: '2026-12-10T14:00:00Z',
  slaStatus: 'AT_RISK',
  technicianId: null,
  technicianName: null,
}

const ON_TIME = {
  ...AT_RISK,
  id: 3,
  scooterCode: 'AV-05',
  storeName: 'Aveiro',
  reason: 'LOW_BATTERY',
  description: null,
  dueAt: '2026-12-10T21:00:00Z',
  slaStatus: 'ON_TIME',
}

async function openPage(response, role = 'TECHNICIAN') {
  stubApi({ [TICKETS]: response })
  loggedInAs(role)
  renderAt('/tickets')
  await screen.findByRole('heading', { name: 'Tickets' })
}

async function listedTickets() {
  return within(await screen.findByRole('list', { name: 'Tickets' })).getAllByRole('listitem')
}

describe('TicketsPage (HE-62)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it.each(['OPERATOR', 'TECHNICIAN'])(
    'when %s opens it, lists the tickets in the order of the API, the earliest deadline first (BR9)',
    async (role) => {
      await openPage(json(200, [BREACHED, AT_RISK, ON_TIME]), role)

      const codes = (await listedTickets()).map((item) => within(item).getByTestId('ticket-scooter').textContent)
      expect(codes).toEqual(['AV-02', 'IL-01', 'AV-05'])
    },
  )

  it('marks in words the tickets at risk and breached, and not the others (BR16)', async () => {
    await openPage(json(200, [BREACHED, AT_RISK, ON_TIME]))

    const [breached, atRisk, onTime] = await listedTickets()
    expect(within(breached).getByTestId('ticket-mark')).toHaveTextContent('SLA breached')
    expect(within(atRisk).getByTestId('ticket-mark')).toHaveTextContent('At risk')
    expect(within(onTime).queryByTestId('ticket-mark')).not.toBeInTheDocument()
  })

  it('shows the store and the technician of each ticket, or that nobody has it', async () => {
    await openPage(json(200, [BREACHED, AT_RISK]))

    const [assigned, open] = await listedTickets()
    expect(within(assigned).getByText('Aveiro')).toBeInTheDocument()
    expect(within(assigned).getByText('Tiago')).toBeInTheDocument()
    expect(within(open).getByText('Ílhavo')).toBeInTheDocument()
    expect(within(open).getByText('Not assigned')).toBeInTheDocument()
  })

  it.each([
    { ticket: BREACHED, shown: 'Fault: BRAKE' },
    { ticket: AT_RISK, shown: 'Brake lever is loose' },
    { ticket: ON_TIME, shown: 'Low battery' },
    { ticket: { ...ON_TIME, reason: 'VANDALISM' }, shown: 'VANDALISM' },
  ])('when the reason is $ticket.reason, shows "$shown"', async ({ ticket, shown }) => {
    await openPage(json(200, [ticket]))

    const [item] = await listedTickets()
    expect(within(item).getByTestId('ticket-reason')).toHaveTextContent(shown)
  })

  it.each([
    { season: 'winter (Lisbon is UTC)', dueAt: '2026-12-10T21:00:00Z', shown: '10 Dec, 21:00' },
    { season: 'summer (Lisbon is UTC+1)', dueAt: '2026-07-10T20:00:00Z', shown: '10 Jul, 21:00' },
  ])('when the ticket is due in $season, shows its deadline in Lisbon time', async ({ dueAt, shown }) => {
    await openPage(json(200, [{ ...ON_TIME, dueAt }]))

    const [item] = await listedTickets()
    expect(within(item).getByTestId('ticket-due')).toHaveTextContent(shown)
  })

  it('when there are no open tickets, says so', async () => {
    await openPage(json(200, []))

    expect(await screen.findByText('There are no open tickets.')).toBeInTheDocument()
  })

  it('when the tickets cannot be loaded, says so', async () => {
    await openPage(json(500, { status: 500 }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The tickets could not be loaded. Try again.')
    expect(screen.queryByText('There are no open tickets.')).not.toBeInTheDocument()
  })

  it('when the page stays open, reads the tickets again every minute, so that the marks are up to date', async () => {
    vi.useFakeTimers()
    let answer = json(200, [{ ...AT_RISK, slaStatus: 'ON_TIME' }])
    stubApi({ [TICKETS]: () => answer })
    loggedInAs('TECHNICIAN')
    renderAt('/tickets')
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.queryByTestId('ticket-mark')).not.toBeInTheDocument()

    answer = json(200, [AT_RISK])
    await act(() => vi.advanceTimersByTimeAsync(60_000))

    expect(screen.getByTestId('ticket-mark')).toHaveTextContent('At risk')
  })

  it('when a later read fails, keeps the list and says so until a read works again', async () => {
    vi.useFakeTimers()
    let answer = json(200, [AT_RISK])
    stubApi({ [TICKETS]: () => answer })
    loggedInAs('TECHNICIAN')
    renderAt('/tickets')
    await act(() => vi.advanceTimersByTimeAsync(0))

    answer = json(500, { status: 500 })
    await act(() => vi.advanceTimersByTimeAsync(60_000))
    expect(screen.getByRole('alert')).toHaveTextContent('The tickets could not be loaded. Try again.')
    expect(screen.getByTestId('ticket-scooter')).toHaveTextContent('IL-01')

    answer = json(200, [AT_RISK])
    await act(() => vi.advanceTimersByTimeAsync(60_000))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('when a read takes more than a minute, waits for it before reading again', async () => {
    vi.useFakeTimers()
    let finish
    const slow = new Promise((resolve) => {
      finish = resolve
    })
    const read = vi.fn(() => slow)
    stubApi({ [TICKETS]: read })
    loggedInAs('TECHNICIAN')
    renderAt('/tickets')
    await act(() => vi.advanceTimersByTimeAsync(0))
    const firstReads = read.mock.calls.length // StrictMode opens the page twice
    await act(() => vi.advanceTimersByTimeAsync(90_000))
    expect(read).toHaveBeenCalledTimes(firstReads)

    finish(json(200, [AT_RISK]))
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('ticket-scooter')).toHaveTextContent('IL-01')

    await act(() => vi.advanceTimersByTimeAsync(60_000))
    expect(read).toHaveBeenCalledTimes(firstReads + 1)
  })

  it('when the API answers 401, goes back to the log-in page', async () => {
    stubApi({ [TICKETS]: json(401, { status: 401 }) })
    loggedInAs('TECHNICIAN')
    renderAt('/tickets')

    expect(await screen.findByRole('button', { name: 'Log in' })).toBeInTheDocument()
    expect(loadSession()).toBeNull()
  })

  it.each(['COURIER', 'CHAIN_MANAGER', 'ADMIN'])(
    'when %s opens it, shows the forbidden page and does not call the API',
    (role) => {
      stubApi()
      loggedInAs(role)
      renderAt('/tickets')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(fetch).not.toHaveBeenCalledWith(TICKETS, expect.anything())
    },
  )
})

const TICKET_7 = '/api/v1/maintenance-tickets/7'

/** A ticket of the technician Tiago, who can close it. */
const MINE = {
  id: 7,
  scooterCode: 'AV-07',
  storeName: 'Aveiro',
  reason: 'LOW_BATTERY',
  faultCode: null,
  description: null,
  status: 'ASSIGNED',
  openedAt: '2026-12-10T11:00:00Z',
  dueAt: '2026-12-10T21:00:00Z',
  slaStatus: 'ON_TIME',
  technicianId: 21,
  technicianName: 'Tiago',
  closable: true,
  chargeIfDamaged: 600,
}

/** A ticket of another technician, which the caller cannot close. */
const OTHERS = { ...MINE, id: 8, scooterCode: 'AV-08', technicianId: 22, technicianName: 'Rita', closable: false }

describe('closing a ticket on the Tickets page (HE-203)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  async function openPage(role, responses = {}) {
    stubApi({ [TICKETS]: json(200, [MINE, OTHERS]), ...responses })
    loggedInAs(role)
    renderAt('/tickets')
    await screen.findByText('AV-07')
  }

  function cardOf(scooterCode) {
    return screen.getByText(scooterCode).closest('li')
  }

  function closingRequest() {
    return fetch.mock.calls.find(([url, sent]) => url === TICKET_7 && sent?.method === 'PATCH')
  }

  it('when a technician opens it, offers to close only the tickets they can close', async () => {
    await openPage('TECHNICIAN')

    expect(screen.getByRole('button', { name: 'Close ticket 7' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close ticket 8' })).not.toBeInTheDocument()
  })

  it('when an operator opens it, offers to close every ticket the operator can close', async () => {
    await openPage('OPERATOR', { [TICKETS]: json(200, [MINE, { ...OTHERS, closable: true }]) })

    expect(screen.getByRole('button', { name: 'Close ticket 7' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Close ticket 8' })).toBeInTheDocument()
  })

  it('when the technician closes a ticket with no damage, sends it resolved with NONE and takes it off the list', async () => {
    await openPage('TECHNICIAN', { [TICKET_7]: () => json(200, { ...MINE, status: 'RESOLVED', damage: 'NONE' }) })

    fireEvent.click(screen.getByRole('button', { name: 'Close ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is closed.')
    expect(JSON.parse(closingRequest()[1].body)).toEqual({ status: 'RESOLVED', damage: 'NONE' })
    expect(screen.queryByText('AV-07')).not.toBeInTheDocument()
    expect(screen.getByText('AV-08')).toBeInTheDocument()
  })

  it.each([
    ['damaged by negligence', 'NEGLIGENCE'],
    ['missing', 'MISSING'],
  ])('when the technician records the scooter as %s, sends that damage (BR11)', async (_label, damage) => {
    await openPage('TECHNICIAN', { [TICKET_7]: () => json(200, { ...MINE, status: 'RESOLVED', damage }) })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: damage } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is closed.')
    expect(JSON.parse(closingRequest()[1].body)).toEqual({ status: 'RESOLVED', damage })
  })

  it('when the technician records the scooter as missing, says it is inactive until an operator reactivates or retires it', async () => {
    await openPage('TECHNICIAN', { [TICKET_7]: () => json(200, { ...MINE, status: 'RESOLVED', damage: 'MISSING' }) })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'MISSING' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent(
      'Ticket 7 is closed. Scooter AV-07 is inactive until an operator reactivates it, if it is found, or retires it.',
    )
  })

  it('when the technician records damage and closes the ticket, asks first and sends nothing until confirmed (BR11)', async () => {
    await openPage('TECHNICIAN', { [TICKET_7]: () => json(200, { ...MINE, status: 'RESOLVED', damage: 'NEGLIGENCE' }) })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'NEGLIGENCE' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))

    expect(screen.getByTestId('ticket-7-confirm')).toHaveTextContent(
      'The chain is charged for the scooter at its contract value.',
    )
    expect(closingRequest()).toBeUndefined()

    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is closed.')
    expect(JSON.parse(closingRequest()[1].body)).toEqual({ status: 'RESOLVED', damage: 'NEGLIGENCE' })
  })

  it('when the damage would be charged for a long range scooter, the confirmation says the chain is charged €900.00 (BR11)', async () => {
    await openPage('TECHNICIAN', { [TICKETS]: json(200, [{ ...MINE, chargeIfDamaged: 900 }]) })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'NEGLIGENCE' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))

    expect(screen.getByTestId('ticket-7-confirm')).toHaveTextContent('The chain is charged €900.00 for the scooter.')
  })

  it('when the technician cancels the confirmation, keeps the ticket open and sends nothing (BR11)', async () => {
    await openPage('TECHNICIAN')

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'MISSING' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Cancel closing ticket 7' }))

    expect(screen.queryByTestId('ticket-7-confirm')).not.toBeInTheDocument()
    expect(closingRequest()).toBeUndefined()
    expect(screen.getByText('AV-07')).toBeInTheDocument()
  })

  it('when the damage charge is paid, says the amount charged to the chain (BR11)', async () => {
    await openPage('TECHNICIAN', {
      [TICKET_7]: () =>
        json(200, {
          ...MINE,
          status: 'RESOLVED',
          damage: 'NEGLIGENCE',
          damageCharge: { amount: 600, status: 'PAID' },
        }),
    })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'NEGLIGENCE' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent(
      'Ticket 7 is closed. The damage charge of €600.00 to the chain was paid.',
    )
  })

  it('when Stripe refuses the damage charge, says the charge was refused and not that it was paid (BR11)', async () => {
    await openPage('TECHNICIAN', {
      [TICKET_7]: () =>
        json(200, {
          ...MINE,
          status: 'RESOLVED',
          damage: 'NEGLIGENCE',
          damageCharge: { amount: 600, status: 'FAILED' },
        }),
    })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'NEGLIGENCE' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    const notice = await screen.findByTestId('tickets-notice')
    expect(notice).toHaveTextContent('Ticket 7 is closed. The damage charge of €600.00 to the chain was refused.')
    expect(notice).not.toHaveTextContent('was paid')
  })

  it('when a missing scooter is charged, says the charge and that the scooter is inactive (BR11)', async () => {
    await openPage('TECHNICIAN', {
      [TICKET_7]: () =>
        json(200, {
          ...MINE,
          status: 'RESOLVED',
          damage: 'MISSING',
          damageCharge: { amount: 900, status: 'PAID' },
        }),
    })

    fireEvent.change(within(cardOf('AV-07')).getByLabelText('Damage of ticket 7'), { target: { value: 'MISSING' } })
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Close ticket 7' }))
    fireEvent.click(within(cardOf('AV-07')).getByRole('button', { name: 'Confirm closing ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent(
      'Ticket 7 is closed. The damage charge of €900.00 to the chain was paid. Scooter AV-07 is inactive until an operator reactivates it, if it is found, or retires it.',
    )
  })

  it('when the backend refuses the closing, shows why and keeps the ticket in the list', async () => {
    await openPage('TECHNICIAN', {
      [TICKET_7]: () => json(403, { detail: 'Ticket 7 is assigned to another technician.' }),
    })

    fireEvent.click(screen.getByRole('button', { name: 'Close ticket 7' }))

    expect(await screen.findByTestId('tickets-message')).toHaveTextContent(
      'Ticket 7 is assigned to another technician.',
    )
    expect(screen.getByText('AV-07')).toBeInTheDocument()
  })
})
