import { act, fireEvent, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

const ACTIVE = '/api/v1/bookings?active=true'
const USE = '/api/v1/bookings/7'

// Winter: Lisbon is UTC+0, so 19:00 UTC is 19:00 in Lisbon.
const IN_USE = {
  id: 7,
  scooterCode: 'AV-01',
  status: 'IN_USE',
  deliveryAddress: 'Rua Direita 10, Aveiro',
  deliveryDistanceKm: 1.5,
  shiftId: 9,
  reservedAt: null,
  startedAt: '2026-12-09T19:00:00Z',
}

function ended(amount) {
  return {
    id: 7,
    scooterCode: 'AV-01',
    status: 'ENDED',
    startedAt: '2026-12-09T19:00:00Z',
    endedAt: '2026-12-09T19:40:00Z',
    overtimeCharge: { amount, currency: 'EUR', chargedTo: 'CHAIN' },
  }
}

/** The courier opens the page with these answers of the API. */
async function openMyUse(answers) {
  stubApi(answers)
  loggedInAs('COURIER')
  renderAt('/my-use')
  await screen.findByRole('heading', { name: 'My use' })
}

describe('MyUsePage (HE-34)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when the courier has a use in progress, shows its scooter, start in Lisbon time and delivery', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]) })

    expect(await screen.findByTestId('use-scooter')).toHaveTextContent('AV-01')
    expect(screen.getByTestId('use-started')).toHaveTextContent('19:00')
    expect(screen.getByText('Rua Direita 10, Aveiro')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'End use' })).toBeEnabled()
  })

  it('whenTheUseStartedOnAnEarlierDay_thenShowsTheDateAndTheTime', async () => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-12-11T15:00:00Z'))
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]) })

    expect(await screen.findByTestId('use-started')).toHaveTextContent('9 Dec 2026, 19:00')
  })

  it('whenTheUseStartedToday_thenShowsOnlyTheTime', async () => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-12-09T21:00:00Z'))
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]) })

    const started = await screen.findByTestId('use-started')
    expect(started).toHaveTextContent('19:00')
    expect(started).not.toHaveTextContent('Dec')
  })

  it('when the courier ends the use, sends the update of the booking to ENDED', async () => {
    const patch = vi.fn(() => json(200, ended(0)))
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: patch })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    await screen.findByTestId('use-ended')
    const [request] = patch.mock.calls[0]
    expect(request.method).toBe('PATCH')
    expect(JSON.parse(request.body)).toEqual({ status: 'ENDED' })
    expect(new Headers(request.headers).get('Authorization')).toBe('Bearer token-of-COURIER')
  })

  it('BR7: when the use had overtime, says what the chain is charged and that the courier pays nothing', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: json(200, ended(2)) })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Use of AV-01 ended at 19:40.')
    expect(screen.getByTestId('overtime-charge')).toHaveTextContent(
      'Overtime charged to the chain: €2.00. You pay nothing.',
    )
    expect(screen.queryByRole('button', { name: 'End use' })).not.toBeInTheDocument()
  })

  it('BR7: when the use had no overtime, says that nothing is charged', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: json(200, ended(0)) })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    expect(await screen.findByTestId('overtime-charge')).toHaveTextContent('No overtime charged.')
  })

  it('BR12: when the platform refuses the end, shows its reason and keeps the use', async () => {
    await openMyUse({
      [ACTIVE]: json(200, [IN_USE]),
      [USE]: json(422, {
        rule: 'BR12',
        detail: 'Scooter AV-01 is 51 m from its store, outside the parking area of 50 m',
      }),
    })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Scooter AV-01 is 51 m from its store, outside the parking area of 50 m',
    )
    expect(screen.getByTestId('use-scooter')).toHaveTextContent('AV-01')
    expect(screen.getByRole('button', { name: 'End use' })).toBeEnabled()
  })

  it('after the use ends, moves the focus to the result, so keyboard users keep their place', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: json(200, ended(0)) })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    await waitFor(() => expect(screen.getByTestId('use-ended')).toHaveFocus())
  })

  it('when the use is no longer in progress (an earlier answer was lost), loads the active booking again', async () => {
    // The use was ended by a request whose answer never came: the platform has no use in progress.
    let endedBefore = false
    await openMyUse({
      [ACTIVE]: () => json(200, endedBefore ? [] : [IN_USE]),
      [USE]: () => {
        endedBefore = true
        return json(404, { title: 'No use in progress', detail: 'No use 7 in progress' })
      },
    })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    expect(await screen.findByTestId('no-use')).toHaveTextContent('You have no use in progress.')
    expect(screen.queryByRole('button', { name: 'End use' })).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('when the end fails without a reason, says to try again', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: () => Promise.reject(new Error('offline')) })

    fireEvent.click(await screen.findByRole('button', { name: 'End use' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The use could not be ended. Try again.')
  })

  it('when the courier has no active booking, says there is no use in progress', async () => {
    await openMyUse({ [ACTIVE]: json(200, []) })

    expect(await screen.findByTestId('no-use')).toHaveTextContent('You have no use in progress.')
    expect(screen.queryByRole('button', { name: 'End use' })).not.toBeInTheDocument()
  })

  it('when the active booking is a reservation, says to start its use from Available scooters', async () => {
    await openMyUse({
      [ACTIVE]: json(200, [{ ...IN_USE, status: 'RESERVED', reservedAt: '2026-12-09T18:55:00Z', startedAt: null }]),
    })

    expect(await screen.findByTestId('reservation')).toHaveTextContent(
      'You reserved AV-01. Start its use from Available scooters.',
    )
    expect(screen.queryByRole('button', { name: 'End use' })).not.toBeInTheDocument()
  })

  it('when the use cannot be loaded, says so', async () => {
    await openMyUse({ [ACTIVE]: json(500, {}) })

    expect(await screen.findByRole('alert')).toHaveTextContent('Your use could not be loaded. Try again.')
  })
})

describe('MyUsePage, report a problem (HE-201)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  async function reportProblem(text) {
    fireEvent.change(await screen.findByLabelText('Problem with the scooter'), { target: { value: text } })
    fireEvent.click(screen.getByRole('button', { name: 'Report problem' }))
  }

  it('when the courier reports a problem, sends it as an update of the booking and says what happens next', async () => {
    const patch = vi.fn(() => json(200, { ...IN_USE, problem: 'The brakes are loose' }))
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: patch })

    await reportProblem('The brakes are loose')

    expect(await screen.findByTestId('problem-reported')).toHaveTextContent(
      'Problem reported: “The brakes are loose”. The scooter goes to maintenance when you end the use. You pay nothing.',
    )
    const [request] = patch.mock.calls[0]
    expect(request.method).toBe('PATCH')
    expect(JSON.parse(request.body)).toEqual({ problem: 'The brakes are loose' })
    expect(screen.getByRole('button', { name: 'End use' })).toBeEnabled()
  })

  it('when the use already has a reported problem, shows it', async () => {
    await openMyUse({ [ACTIVE]: json(200, [{ ...IN_USE, problem: 'A flat tyre' }]) })

    expect(await screen.findByTestId('problem-reported')).toHaveTextContent('Problem reported: “A flat tyre”.')
  })

  it.each(['A flat tyre.', 'The brakes do not work!', 'Is the light broken?', 'It makes a noise…'])(
    'when the problem "%s" ends with its own punctuation, adds no full stop after the quote',
    async (problem) => {
      await openMyUse({ [ACTIVE]: json(200, [{ ...IN_USE, problem }]) })

      expect(await screen.findByTestId('problem-reported')).toHaveTextContent(
        `Problem reported: “${problem}” The scooter goes to maintenance when you end the use. You pay nothing.`,
      )
    },
  )

  it('says the problem has at most 500 characters', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]) })

    expect(await screen.findByLabelText('Problem with the scooter')).toHaveAccessibleDescription(
      'Up to 500 characters.',
    )
  })

  it('does not send a blank problem', async () => {
    const patch = vi.fn(() => json(200, IN_USE))
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: patch })

    await reportProblem('   ')

    expect(screen.getByRole('button', { name: 'Report problem' })).toBeDisabled()
    expect(patch).not.toHaveBeenCalled()
  })

  it('limits the problem to 500 characters, as the platform does', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]) })

    expect(await screen.findByLabelText('Problem with the scooter')).toHaveAttribute('maxLength', '500')
  })

  it('when the platform says the use is not in progress, tells the courier in their own words and keeps the use', async () => {
    await openMyUse({
      [ACTIVE]: json(200, [IN_USE]),
      [USE]: json(409, { detail: 'Booking 7 is not a use in progress' }),
    })

    await reportProblem('The brakes are loose')

    expect(await screen.findByTestId('report-error')).toHaveTextContent(
      'This use is no longer in progress, so the problem cannot be reported.',
    )
    expect(screen.queryByText(/Booking 7/)).not.toBeInTheDocument()
    expect(screen.getByTestId('use-scooter')).toHaveTextContent('AV-01')
    expect(screen.queryByTestId('problem-reported')).not.toBeInTheDocument()
  })

  it('when the platform refuses the report for another reason, shows the reason it gives', async () => {
    await openMyUse({
      [ACTIVE]: json(200, [IN_USE]),
      [USE]: json(400, { detail: 'The problem has at most 500 characters' }),
    })

    await reportProblem('The brakes are loose')

    expect(await screen.findByTestId('report-error')).toHaveTextContent('The problem has at most 500 characters')
  })

  it('when a problem was already reported, says that a new report replaces it', async () => {
    await openMyUse({ [ACTIVE]: json(200, [{ ...IN_USE, problem: 'The brakes are loose' }]) })

    expect(await screen.findByLabelText('Problem with the scooter')).toHaveAccessibleDescription(
      'Up to 500 characters. Reporting again replaces your previous report.',
    )
  })

  it('when the report fails without a reason, says to try again', async () => {
    await openMyUse({ [ACTIVE]: json(200, [IN_USE]), [USE]: json(500, {}) })

    await reportProblem('The brakes are loose')

    expect(await screen.findByTestId('report-error')).toHaveTextContent('The problem could not be reported. Try again.')
  })
})

describe('MyUsePage report and read at the same time (HE-201)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('whenAReadStartedBeforeTheReportAnswersAfterIt_thenTheReportStaysOnThePage', async () => {
    vi.useFakeTimers()
    let slow = false
    let answerTheSlowRead
    stubApi({
      [ACTIVE]: () =>
        slow
          ? new Promise((resolve) => {
              answerTheSlowRead = () => resolve(json(200, [IN_USE]))
            })
          : json(200, [IN_USE]),
      [USE]: json(200, { ...IN_USE, problem: 'The brakes are loose' }),
    })
    loggedInAs('COURIER')
    renderAt('/my-use')
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('use-scooter')).toHaveTextContent('AV-01')

    // The read of the next 30 s starts and waits for its answer: the use without the problem.
    slow = true
    await act(() => vi.advanceTimersByTimeAsync(30_000))
    slow = false
    fireEvent.change(screen.getByLabelText('Problem with the scooter'), { target: { value: 'The brakes are loose' } })
    fireEvent.click(screen.getByRole('button', { name: 'Report problem' }))
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('problem-reported')).toBeInTheDocument()

    await act(async () => {
      answerTheSlowRead()
      await vi.advanceTimersByTimeAsync(0)
    })

    expect(screen.getByTestId('problem-reported')).toHaveTextContent('The brakes are loose')
  })
})

describe('MyUsePage low battery (HE-199, BR8)', () => {
  const LOW_BATTERY = 'Battery low: return the scooter to your store.'

  afterEach(() => {
    vi.restoreAllMocks()
    vi.useRealTimers()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('whenTheUseHasLowBattery_thenShowsTheAlertAboveTheUse', async () => {
    await openMyUse({ [ACTIVE]: json(200, [{ ...IN_USE, lowBattery: true }]) })

    const alert = await screen.findByTestId('low-battery')
    expect(alert).toHaveRole('alert')
    expect(alert.tagName).toBe('P')
    expect(alert).toHaveTextContent(LOW_BATTERY)
    expect(alert.compareDocumentPosition(screen.getByTestId('use-scooter'))).toBe(Node.DOCUMENT_POSITION_FOLLOWING)
  })

  it('whenTheUseDoesNotHaveLowBattery_thenShowsNoAlert', async () => {
    await openMyUse({ [ACTIVE]: json(200, [{ ...IN_USE, lowBattery: false }]) })

    await screen.findByTestId('use-scooter')
    expect(screen.queryByTestId('low-battery')).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('whenTheBatteryGetsLowDuringTheUse_thenShowsTheAlertAfterTheNextReadIn30Seconds', async () => {
    vi.useFakeTimers()
    let answer = json(200, [{ ...IN_USE, lowBattery: false }])
    stubApi({ [ACTIVE]: () => answer })
    loggedInAs('COURIER')
    renderAt('/my-use')
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('use-scooter')).toHaveTextContent('AV-01')
    expect(screen.queryByTestId('low-battery')).not.toBeInTheDocument()

    answer = json(200, [{ ...IN_USE, lowBattery: true }])
    await act(() => vi.advanceTimersByTimeAsync(29_000))
    expect(screen.queryByTestId('low-battery')).not.toBeInTheDocument()
    await act(() => vi.advanceTimersByTimeAsync(1_000))

    expect(screen.getByTestId('low-battery')).toHaveTextContent(LOW_BATTERY)
  })

  it('whenTheTabIsHidden_thenPausesTheReadsAndReadsAtOnceWhenShownAgain', async () => {
    vi.useFakeTimers()
    let hidden = false
    vi.spyOn(document, 'hidden', 'get').mockImplementation(() => hidden)
    let answer = json(200, [{ ...IN_USE, lowBattery: false }])
    const read = vi.fn(() => answer)
    stubApi({ [ACTIVE]: read })
    loggedInAs('COURIER')
    renderAt('/my-use')
    await act(() => vi.advanceTimersByTimeAsync(0))
    const readsBefore = read.mock.calls.length

    hidden = true
    await act(() => vi.advanceTimersByTimeAsync(120_000))
    expect(read).toHaveBeenCalledTimes(readsBefore)

    answer = json(200, [{ ...IN_USE, lowBattery: true }])
    hidden = false
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'))
      await vi.advanceTimersByTimeAsync(0)
    })

    expect(read).toHaveBeenCalledTimes(readsBefore + 1)
    expect(screen.getByTestId('low-battery')).toHaveTextContent(LOW_BATTERY)
  })

  it('whenTheUseEnds_thenStopsReadingTheBooking', async () => {
    vi.useFakeTimers()
    const read = vi.fn(() => json(200, [{ ...IN_USE, lowBattery: true }]))
    stubApi({ [ACTIVE]: read, [USE]: json(200, ended(0)) })
    loggedInAs('COURIER')
    renderAt('/my-use')
    await act(() => vi.advanceTimersByTimeAsync(0))

    fireEvent.click(screen.getByRole('button', { name: 'End use' }))
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByTestId('use-ended')).toBeInTheDocument()
    const readsBefore = read.mock.calls.length
    await act(() => vi.advanceTimersByTimeAsync(90_000))

    expect(read).toHaveBeenCalledTimes(readsBefore)
    expect(screen.queryByTestId('low-battery')).not.toBeInTheDocument()
  })
})
