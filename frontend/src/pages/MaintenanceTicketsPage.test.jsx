import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where the operator assigns each maintenance ticket to an active technician (HE-202). The
// tickets come from GET /api/v1/maintenance-tickets, the technicians from GET /api/v1/technicians and
// the assignment is PATCH /api/v1/maintenance-tickets/{id} with {technicianId}.

const TICKETS = '/api/v1/maintenance-tickets'
const TECHNICIANS = '/api/v1/technicians'
const TICKET_7 = '/api/v1/maintenance-tickets/7'

const ANA = { id: 21, name: 'Ana Costa', email: 'ana@example.test' }
const BRUNO = { id: 22, name: null, email: 'bruno@example.test' }

function ticket(id, status, technicianId = null) {
  return { id, scooterCode: `SC-${id}`, reason: 'LOW_BATTERY', status, technicianId }
}

/** The operator opens the page; each URL answers with the given response unless overridden. */
function openAsOperator(responses = {}) {
  stubApi({
    [TICKETS]: json(200, [ticket(7, 'OPEN'), ticket(8, 'ASSIGNED', 22), ticket(9, 'RESOLVED', 21)]),
    [TECHNICIANS]: json(200, [ANA, BRUNO]),
    ...responses,
  })
  loggedInAs('OPERATOR')
  renderAt('/maintenance-tickets')
}

describe('Maintenance tickets page', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it.each(['ADMIN', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER'])(
      'when a user with role %s opens it, shows the forbidden page',
      (role) => {
        stubApi()
        loggedInAs(role)
        renderAt('/maintenance-tickets')

        expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      },
    )
  })

  it('when the operator opens it, lists each ticket with its scooter, reason and status, read with the token', async () => {
    openAsOperator()

    const open = await screen.findByTestId('ticket-7')
    expect(within(open).getByText('SC-7')).toBeInTheDocument()
    expect(within(open).getByText('Open')).toBeInTheDocument()
    expect(within(screen.getByTestId('ticket-8')).getByText('Assigned')).toBeInTheDocument()

    const [, request] = fetch.mock.calls.find(([url]) => url === TICKETS)
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
  })

  it('when an operator reported the problem, shows it as the reason of the ticket', async () => {
    openAsOperator({ [TICKETS]: json(200, [{ ...ticket(7, 'OPEN'), reason: 'OPERATOR_REPORT' }]) })

    expect(await within(await screen.findByTestId('ticket-7')).findByText('Operator report')).toBeInTheDocument()
  })

  it('when the courier reported the problem during a use, shows it as the reason of the ticket (HE-201)', async () => {
    openAsOperator({ [TICKETS]: json(200, [{ ...ticket(7, 'OPEN'), reason: 'COURIER_REPORT' }]) })

    expect(await screen.findByText('Courier report')).toBeInTheDocument()
  })

  it('when a ticket is assigned, shows its technician by name, or by email when the name is missing', async () => {
    openAsOperator()

    expect(await within(await screen.findByTestId('ticket-8')).findByText('bruno@example.test')).toBeInTheDocument()
    expect(within(screen.getByTestId('ticket-7')).getByText('Not assigned')).toBeInTheDocument()
  })

  it('when a ticket is open, offers every active technician to choose from', async () => {
    openAsOperator()

    const choice = within(await screen.findByTestId('ticket-7')).getByLabelText('Technician for ticket 7')
    expect(within(choice).getByRole('option', { name: 'Ana Costa' })).toBeInTheDocument()
    expect(within(choice).getByRole('option', { name: 'bruno@example.test' })).toBeInTheDocument()
  })

  it('when there are no active technicians, says so and cannot assign', async () => {
    openAsOperator({ [TECHNICIANS]: json(200, []) })

    expect(await screen.findByText('There are no active technicians to assign.')).toBeInTheDocument()
    const row = within(await screen.findByTestId('ticket-7'))
    expect(row.getByRole('button', { name: 'Assign ticket 7' })).toBeDisabled()
  })

  it('when the operator chooses a technician and assigns the ticket, sends it and shows the ticket assigned to them', async () => {
    openAsOperator({ [TICKET_7]: () => json(200, ticket(7, 'ASSIGNED', 21)) })

    const row = within(await screen.findByTestId('ticket-7'))
    fireEvent.change(row.getByLabelText('Technician for ticket 7'), { target: { value: '21' } })
    fireEvent.click(row.getByRole('button', { name: 'Assign ticket 7' }))

    expect(await screen.findByTestId('tickets-notice')).toHaveTextContent('Ticket 7 is assigned to Ana Costa.')
    const [, request] = fetch.mock.calls.find(([url, sent]) => url === TICKET_7 && sent?.method === 'PATCH')
    expect(request.headers.get('Authorization')).toBe('Bearer token-of-OPERATOR')
    expect(JSON.parse(request.body)).toEqual({ technicianId: 21 })
    expect(within(screen.getByTestId('ticket-7')).getByText('Assigned')).toBeInTheDocument()
  })

  it('when the ticket is resolved, its assign controls are disabled and say why', async () => {
    openAsOperator()

    const row = within(await screen.findByTestId('ticket-9'))
    expect(row.getByLabelText('Technician for ticket 9')).toBeDisabled()
    expect(row.getByRole('button', { name: 'Assign ticket 9' })).toBeDisabled()
    expect(row.getByRole('button', { name: 'Assign ticket 9' })).toHaveAccessibleDescription(
      'A resolved ticket cannot be reassigned.',
    )
  })

  it('when the backend refuses the assignment, shows why and keeps the ticket as it was', async () => {
    openAsOperator({
      [TICKET_7]: () => json(409, { detail: 'Ticket 7 is resolved and cannot be reassigned.' }),
    })

    const row = within(await screen.findByTestId('ticket-7'))
    fireEvent.change(row.getByLabelText('Technician for ticket 7'), { target: { value: '21' } })
    fireEvent.click(row.getByRole('button', { name: 'Assign ticket 7' }))

    expect(await screen.findByTestId('tickets-message')).toHaveTextContent(
      'Ticket 7 is resolved and cannot be reassigned.',
    )
    expect(within(screen.getByTestId('ticket-7')).getByText('Open')).toBeInTheDocument()
  })

  it('when the tickets cannot be read, says so', async () => {
    openAsOperator({ [TICKETS]: json(500, null) })

    expect(await screen.findByTestId('tickets-message')).toHaveTextContent('The tickets could not be read. Try again.')
  })
})
