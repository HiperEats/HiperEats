import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where the chain manager changes the rules of use for every store (HE-483, API
// /api/v1/rules): the reservation validity (BR5) and the low-battery alert level (BR8).

const RULES = '/api/v1/rules'
const DEFAULTS = { reservationValidityMinutes: 15, lowBatteryAlertLevelPercent: 15 }

function fillIn({ validity, alertLevel }) {
  if (validity !== undefined) {
    fireEvent.change(screen.getByLabelText('Reservation validity (minutes)'), { target: { value: validity } })
  }
  if (alertLevel !== undefined) {
    fireEvent.change(screen.getByLabelText('Low-battery alert level (%)'), { target: { value: alertLevel } })
  }
}

function save() {
  fireEvent.click(screen.getByRole('button', { name: 'Save' }))
}

function puts() {
  return fetch.mock.calls.filter(([url, request]) => url === RULES && request?.method === 'PUT')
}

/** Opens the page as the chain manager and waits until the current rules are shown. */
async function openAsChainManager(responses = {}) {
  stubApi({ [RULES]: json(200, DEFAULTS), ...responses })
  loggedInAs('CHAIN_MANAGER')
  renderAt('/rules-of-use')
  await screen.findByLabelText('Reservation validity (minutes)')
}

describe('Rules of use page', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  describe('who sees it', () => {
    it('when the chain manager is logged in, the menu has "Rules of use" and the page opens', async () => {
      await openAsChainManager()

      const menu = screen.getByRole('navigation', { name: 'Main' })
      expect(within(menu).getByRole('link', { name: 'Rules of use' })).toHaveAttribute('href', '/rules-of-use')
      expect(screen.getByRole('heading', { name: 'Rules of use' })).toBeInTheDocument()
    })

    it.each(['COURIER', 'OPERATOR', 'TECHNICIAN', 'ADMIN'])(
      'when %s opens the page, it is forbidden and the rules are not read',
      async (role) => {
        stubApi({ [RULES]: json(200, DEFAULTS) })
        loggedInAs(role)
        renderAt('/rules-of-use')

        expect(await screen.findByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
        expect(fetch.mock.calls.filter(([url]) => url === RULES)).toHaveLength(0)
      },
    )
  })

  describe('the current rules', () => {
    it('when the page opens, it shows the validity and the alert level in effect', async () => {
      await openAsChainManager({
        [RULES]: json(200, { reservationValidityMinutes: 10, lowBatteryAlertLevelPercent: 20 }),
      })

      expect(screen.getByLabelText('Reservation validity (minutes)')).toHaveValue('10')
      expect(screen.getByLabelText('Low-battery alert level (%)')).toHaveValue('20')
    })

    it('when the rules cannot be read, it says so and "Try again" reads them again', async () => {
      let failing = true
      stubApi({ [RULES]: () => (failing ? json(503, {}) : json(200, DEFAULTS)) })
      loggedInAs('CHAIN_MANAGER')
      renderAt('/rules-of-use')

      expect(await screen.findByTestId('rules-load-failure')).toHaveTextContent('The rules of use could not be loaded')
      failing = false
      fireEvent.click(screen.getByTestId('rules-retry'))

      expect(await screen.findByLabelText('Reservation validity (minutes)')).toHaveValue('15')
      expect(screen.queryByTestId('rules-load-failure')).not.toBeInTheDocument()
    })
  })

  describe('changing the rules', () => {
    it('when the chain manager saves 10 minutes and 20 %, it sends both values and confirms', async () => {
      await openAsChainManager({
        [RULES]: (request) =>
          request?.method === 'PUT'
            ? json(200, { reservationValidityMinutes: 10, lowBatteryAlertLevelPercent: 20 })
            : json(200, DEFAULTS),
      })

      fillIn({ validity: '10', alertLevel: '20' })
      save()

      expect(await screen.findByTestId('rules-saved')).toHaveTextContent('Rules of use saved.')
      expect(puts()).toHaveLength(1)
      expect(JSON.parse(puts()[0][1].body)).toEqual({ reservationValidityMinutes: 10, lowBatteryAlertLevelPercent: 20 })
    })

    it.each([
      ['validity', '0', 'rules-validity-error'],
      ['validity', '61', 'rules-validity-error'],
      ['validity', '', 'rules-validity-error'],
      ['validity', '1.5', 'rules-validity-error'],
      ['alertLevel', '0', 'rules-alertLevel-error'],
      ['alertLevel', '100', 'rules-alertLevel-error'],
      ['alertLevel', 'abc', 'rules-alertLevel-error'],
    ])('when the %s is "%s", nothing is sent and the field says why', async (field, value, errorId) => {
      await openAsChainManager()

      fillIn({ [field]: value })
      save()

      expect(await screen.findByTestId(errorId)).toBeInTheDocument()
      expect(puts()).toHaveLength(0)
    })

    it('when the validity is invalid, the field has the focus and its error is linked to it', async () => {
      await openAsChainManager()

      fillIn({ validity: '61' })
      save()

      const field = screen.getByLabelText('Reservation validity (minutes)')
      expect(field).toHaveFocus()
      expect(field).toHaveAttribute('aria-invalid', 'true')
      expect(field).toHaveAttribute('aria-describedby', 'rules-validity-error')
    })

    it('when the limits are on the edge (1 and 60 minutes, 1 and 99 %), they are sent', async () => {
      await openAsChainManager({
        [RULES]: (request) => (request?.method === 'PUT' ? json(200, {}) : json(200, DEFAULTS)),
      })

      fillIn({ validity: '1', alertLevel: '99' })
      save()
      await waitFor(() => expect(puts()).toHaveLength(1))
      fillIn({ validity: '60', alertLevel: '1' })
      save()

      await waitFor(() => expect(puts()).toHaveLength(2))
    })

    it('when the backend refuses the values, the page shows its message and does not confirm', async () => {
      await openAsChainManager({
        [RULES]: (request) =>
          request?.method === 'PUT'
            ? json(400, { detail: 'The reservation validity must be from 1 to 60 minutes: 0' })
            : json(200, DEFAULTS),
      })

      fillIn({ validity: '10' })
      save()

      expect(await screen.findByTestId('rules-failure')).toHaveTextContent(
        'The reservation validity must be from 1 to 60',
      )
      expect(screen.queryByTestId('rules-saved')).not.toBeInTheDocument()
    })

    it('when the request fails, the page says the rules were not saved', async () => {
      await openAsChainManager({
        [RULES]: (request) => (request?.method === 'PUT' ? Promise.reject(new Error('offline')) : json(200, DEFAULTS)),
      })

      fillIn({ validity: '10' })
      save()

      expect(await screen.findByTestId('rules-failure')).toHaveTextContent('The rules of use could not be saved')
    })

    it('while the rules are being saved, the fields cannot be edited, so the page never confirms a value that was not saved', async () => {
      let answer
      await openAsChainManager({
        [RULES]: (request) =>
          request?.method === 'PUT'
            ? new Promise((resolve) => {
                answer = () => resolve(json(200, { reservationValidityMinutes: 10, lowBatteryAlertLevelPercent: 15 }))
              })
            : json(200, DEFAULTS),
      })
      const validity = screen.getByLabelText('Reservation validity (minutes)')
      const alertLevel = screen.getByLabelText('Low-battery alert level (%)')

      fillIn({ validity: '10' })
      save()
      await waitFor(() => expect(validity).toBeDisabled())
      expect(alertLevel).toBeDisabled()
      fillIn({ validity: '30' })
      answer()

      expect(await screen.findByTestId('rules-saved')).toHaveTextContent('Rules of use saved.')
      expect(validity).toHaveValue('10')
      expect(validity).toBeEnabled()
      expect(alertLevel).toBeEnabled()
    })

    it('when a value is edited after saving, the confirmation goes away', async () => {
      await openAsChainManager({
        [RULES]: (request) => (request?.method === 'PUT' ? json(200, DEFAULTS) : json(200, DEFAULTS)),
      })

      save()
      await screen.findByTestId('rules-saved')
      fillIn({ validity: '12' })

      expect(screen.queryByTestId('rules-saved')).not.toBeInTheDocument()
    })
  })
})
