import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where a technician closes the maintenance tickets they can close (HE-203). The tickets come
// from GET /api/v1/maintenance-tickets, which for a technician lists the unresolved tickets that have no
// technician or are assigned to them. Closing is PATCH /api/v1/maintenance-tickets/{id} with
// {status: 'RESOLVED', damage}, where damage is NONE, NEGLIGENCE or MISSING (BR11).

const TICKETS = '/api/v1/maintenance-tickets'
const TICKET_7 = '/api/v1/maintenance-tickets/7'

function ticket(id, status, technicianId = null) {
  return { id, scooterCode: `SC-${id}`, reason: 'LOW_BATTERY', status, technicianId }
}

/** The technician opens the page; each URL answers with the given response unless overridden. */
function openAsTechnician(responses = {}) {
  stubApi({
    [TICKETS]: json(200, [ticket(7, 'ASSIGNED', 21), ticket(8, 'OPEN')]),
    ...responses,
  })
  loggedInAs('TECHNICIAN')
  renderAt('/tickets')
}

function closingRequest() {
  return fetch.mock.calls.find(([url, sent]) => url === TICKET_7 && sent?.method === 'PATCH')
}

describe('Tickets page of a technician', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('lists the tickets the technician can close, with their scooter, reason and status, read with the token', async () => {
    openAsTechnician()

    const assigned = await screen.findByTestId('ticket-7')
    expect(within(assigned).getByText('SC-7')).toBeInTheDocument()
    expect(within(assigned).getByText('Assigned')).toBeInTheDocument()
    expect(within(screen.getByTestId('ticket-8')).getByText('Open')).toBeInTheDocument()

    const [, request] = fetch.mock.calls.find(([url]) => url === TICKETS)
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-TECHNICIAN')
  })

  it('when the technician closes a ticket with no damage, sends it resolved with NONE and shows it closed', async () => {
    openAsTechnician({ [TICKET_7]: () => json(200, { ...ticket(7, 'RESOLVED', 21), damage: 'NONE' }) })

    const row = within(await screen.findByTestId('ticket-7'))
    fireEvent.click(row.getByRole('button', { name: 'Close ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is closed.')
    expect(JSON.parse(closingRequest()[1].body)).toEqual({ status: 'RESOLVED', damage: 'NONE' })
    expect(within(screen.getByTestId('ticket-7')).getByText('Resolved')).toBeInTheDocument()
  })

  it.each([
    ['damaged by negligence', 'NEGLIGENCE'],
    ['missing', 'MISSING'],
  ])('when the technician closes a ticket recording the scooter as %s, sends that damage', async (_label, damage) => {
    openAsTechnician({ [TICKET_7]: () => json(200, { ...ticket(7, 'RESOLVED', 21), damage }) })

    const row = within(await screen.findByTestId('ticket-7'))
    fireEvent.change(row.getByLabelText('Damage of ticket 7'), { target: { value: damage } })
    fireEvent.click(row.getByRole('button', { name: 'Close ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is closed.')
    expect(JSON.parse(closingRequest()[1].body)).toEqual({ status: 'RESOLVED', damage })
  })

  it('when the backend refuses the closing, shows why and keeps the ticket as it was', async () => {
    openAsTechnician({
      [TICKET_7]: () => json(403, { detail: 'Ticket 7 is assigned to another technician.' }),
    })

    const row = within(await screen.findByTestId('ticket-7'))
    fireEvent.click(row.getByRole('button', { name: 'Close ticket 7' }))

    expect(await screen.findByTestId('tickets-message')).toHaveTextContent(
      'Ticket 7 is assigned to another technician.',
    )
    expect(within(screen.getByTestId('ticket-7')).getByText('Assigned')).toBeInTheDocument()
  })

  it('when there are no tickets to close, says so', async () => {
    openAsTechnician({ [TICKETS]: json(200, []) })

    expect(await screen.findByText('There are no tickets you can close.')).toBeInTheDocument()
  })

  it('when the tickets cannot be read, says so', async () => {
    openAsTechnician({ [TICKETS]: json(500, null) })

    expect(await screen.findByTestId('tickets-message')).toHaveTextContent('The tickets could not be read. Try again.')
  })
})
