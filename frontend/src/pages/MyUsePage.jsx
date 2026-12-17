import { useEffect, useRef, useState } from 'react'
import { Bookmark, CircleCheck, CircleParking, Clock, LockKeyhole, MapPin, Scooter } from 'lucide-react'
import { PageHeader } from '../components/UI'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import { lisbonDateTime } from '../lisbonDateTime'
import './MyUsePage.css'

const ACTIVE_BOOKING = '/api/v1/bookings?active=true'
const LOAD_FAILED = 'Your use could not be loaded. Try again.'
const END_FAILED = 'The use could not be ended. Try again.'
const REPORT_FAILED = 'The problem could not be reported. Try again.'
const USE_NOT_IN_PROGRESS = 'This use is no longer in progress, so the problem cannot be reported.'
/** The longest problem the platform keeps (HE-201), as long as the description of a ticket. */
const MAX_PROBLEM_LENGTH = 500
const LOW_BATTERY = 'Battery low: return the scooter to your store.'
/** How often a use in progress is read again, so that a low battery (BR8) shows while the page is open. */
const REFRESH_MS = 30_000

/** Times of the platform, Europe/Lisbon, whatever the zone of the browser. */
const LISBON_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** The calendar day in Lisbon, to tell if two moments are on the same day. */
const LISBON_DAY = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Lisbon', dateStyle: 'short' })

function lisbonTime(isoDateTime) {
  return LISBON_TIME.format(new Date(isoDateTime))
}

/** The time of a use that started today; the date and the time of one that started on an earlier day. */
function lisbonStart(isoDateTime) {
  const startedToday = LISBON_DAY.format(new Date(isoDateTime)) === LISBON_DAY.format(new Date())
  return startedToday ? lisbonTime(isoDateTime) : lisbonDateTime(isoDateTime)
}

/** "€2.00": the overtime charge of an ended use (BR7). */
function euros(amount) {
  return `€${Number(amount).toFixed(2)}`
}

/**
 * The courier's active booking (a reservation or a use), or null when there is none; undefined when
 * the session has expired (the app then shows the log-in page). Throws when it cannot be loaded.
 */
async function fetchActiveBooking() {
  const response = await apiFetch(ACTIVE_BOOKING)
  if (response.status === 401) {
    return undefined
  }
  if (!response.ok) {
    throw new Error(LOAD_FAILED)
  }
  const [active] = await response.json()
  return active ?? null
}

function EndedUse({ ended }) {
  const charge = Number(ended.overtimeCharge.amount)
  const result = useRef(null)
  // The button that ended the use is gone: the focus goes to the result, so that keyboard and
  // screen reader users keep their place.
  useEffect(() => {
    result.current?.focus()
  }, [])
  return (
    <div role="status" className="panel use-ended" data-testid="use-ended" tabIndex={-1} ref={result}>
      <p className="use-ended-title">
        <CircleCheck aria-hidden="true" />
        {`Use of ${ended.scooterCode} ended at ${lisbonTime(ended.endedAt)}.`}
      </p>
      <p data-testid="overtime-charge">
        {charge > 0 ? `Overtime charged to the chain: ${euros(charge)}. You pay nothing.` : 'No overtime charged.'}
      </p>
    </div>
  )
}

/** "“A flat tyre”." but "“A flat tyre.”": the courier's own punctuation ends the sentence, if they wrote one. */
function quoted(text) {
  return /[.!?…]$/.test(text) ? `“${text}”` : `“${text}”.`
}

/**
 * The courier reports a problem with the scooter of their use (HE-201): the use goes on, and the
 * scooter goes to maintenance with a ticket for it when the use ends (BR8). Nothing is charged (BR11).
 */
function ReportProblem({ booking, onReported }) {
  const [problem, setProblem] = useState('')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState(null)

  async function report(event) {
    event.preventDefault()
    setError(null)
    setSending(true)
    try {
      const response = await sendJson(`/api/v1/bookings/${booking.id}`, 'PATCH', { problem: problem.trim() })
      if (response.status === 401) {
        return
      }
      if (response.status === 409) {
        // The platform words this for itself ("Booking 7 is not a use in progress"): say it to the courier.
        setError(USE_NOT_IN_PROGRESS)
        return
      }
      if (!response.ok) {
        setError(await problemMessage(response, REPORT_FAILED))
        return
      }
      onReported(await response.json())
      setProblem('')
    } catch {
      setError(REPORT_FAILED)
    } finally {
      setSending(false)
    }
  }

  return (
    <form className="report-problem" onSubmit={report}>
      {booking.problem && (
        <p role="status" className="problem-reported" data-testid="problem-reported">
          {`Problem reported: ${quoted(booking.problem)} The scooter goes to maintenance when you end the use. You pay nothing.`}
        </p>
      )}
      <label htmlFor="problem">Problem with the scooter</label>
      <textarea
        id="problem"
        data-testid="problem"
        rows={3}
        maxLength={MAX_PROBLEM_LENGTH}
        aria-describedby="problem-hint"
        value={problem}
        onChange={(event) => setProblem(event.target.value)}
      />
      <p id="problem-hint" className="hint">
        {`Up to ${MAX_PROBLEM_LENGTH} characters.`}
        {booking.problem && ' Reporting again replaces your previous report.'}
      </p>
      {error && (
        <p role="alert" className="error" data-testid="report-error">
          {error}
        </p>
      )}
      <button type="submit" disabled={sending || problem.trim() === ''}>
        {sending ? 'Reporting…' : 'Report problem'}
      </button>
    </form>
  )
}

/**
 * The courier's use in progress (HE-34): its scooter and when it started, and "End use" once the
 * scooter is locked at its store. The platform checks the lock and the position of the scooter
 * (BR6, BR12), charges any overtime to the chain (BR7), and sends a scooter with low battery or a
 * fault to maintenance (BR8); a refusal shows the reason the API gives.
 *
 * HE-199: while the use is in progress the page reads it again every 30 s (not while the tab is
 * hidden) and, once the battery of the scooter reaches the low-battery level of BR8 (15 %), alerts
 * the courier to return it to the store. The API says so in `lowBattery`, which stays true for the
 * rest of the use.
 */
export default function MyUsePage({ title }) {
  const [booking, setBooking] = useState(undefined)
  const [loadError, setLoadError] = useState(null)
  const [error, setError] = useState(null)
  const [ending, setEnding] = useState(false)
  const [ended, setEnded] = useState(null)
  // Counts the answers of the platform that replaced the booking (a reported problem): a read that
  // started before the last one holds an older booking and must not replace it.
  const replaced = useRef(0)

  useEffect(() => {
    let current = true
    fetchActiveBooking().then(
      (active) => {
        if (current && active !== undefined) {
          setBooking(active)
        }
      },
      () => {
        if (current) {
          setLoadError(LOAD_FAILED)
        }
      },
    )
    return () => {
      current = false
    }
  }, [])

  // HE-199: read the use again while it is in progress, so that the low-battery alert (BR8) shows
  // without reloading the page. Each read waits for the one before it, and none is kept once the use
  // has ended here (the effect is cleaned up when the booking changes). While the tab is hidden the
  // reads pause; the use is read at once when the tab is shown again.
  const inUseId = booking?.status === 'IN_USE' ? booking.id : null
  useEffect(() => {
    if (inUseId === null) {
      return undefined
    }
    let current = true
    let refresh = null
    let reading = false
    function schedule() {
      refresh = setTimeout(read, REFRESH_MS)
    }
    async function read() {
      refresh = null
      if (document.hidden) {
        return
      }
      reading = true
      const replacedBefore = replaced.current
      try {
        const active = await fetchActiveBooking()
        if (current && active !== undefined && replaced.current === replacedBefore) {
          setBooking(active)
        }
      } catch {
        // A failed read keeps the use on the page; the next one tries again.
      } finally {
        reading = false
        if (current && !document.hidden) {
          schedule()
        }
      }
    }
    function readWhenShown() {
      if (!document.hidden && refresh === null && !reading) {
        void read()
      }
    }
    document.addEventListener('visibilitychange', readWhenShown)
    schedule()
    return () => {
      current = false
      clearTimeout(refresh)
      document.removeEventListener('visibilitychange', readWhenShown)
    }
  }, [inUseId])

  async function endUse() {
    setError(null)
    setEnding(true)
    try {
      const response = await sendJson(`/api/v1/bookings/${booking.id}`, 'PATCH', { status: 'ENDED' })
      if (response.status === 401) {
        return
      }
      if (response.status === 404) {
        // The use is no longer in progress, for example ended by an earlier request whose answer was
        // lost: show what the platform has now.
        try {
          const active = await fetchActiveBooking()
          if (active !== undefined) {
            setBooking(active)
          }
        } catch {
          setLoadError(LOAD_FAILED)
        }
        return
      }
      if (!response.ok) {
        setError(await problemMessage(response, END_FAILED))
        return
      }
      setEnded(await response.json())
      setBooking(null)
    } catch {
      setError(END_FAILED)
    } finally {
      setEnding(false)
    }
  }

  const inUse = booking?.status === 'IN_USE'

  return (
    <section className="my-use">
      <PageHeader title={title} description="View your booking and end your use back at the store." />
      {loadError && (
        <p role="alert" className="error" data-testid="use-error">
          {loadError}
        </p>
      )}
      {booking === undefined && !loadError && <p>Loading your use…</p>}
      {ended && <EndedUse ended={ended} />}
      {booking === null && !ended && (
        <p className="panel use-empty" data-testid="no-use">
          <Scooter aria-hidden="true" />
          You have no use in progress.
        </p>
      )}
      {booking?.status === 'RESERVED' && (
        <p className="panel use-empty" data-testid="reservation">
          <Bookmark aria-hidden="true" />
          {`You reserved ${booking.scooterCode}. Start its use from Available scooters.`}
        </p>
      )}
      {inUse && (
        <div className="panel use-card" data-testid="use-in-progress">
          <div className="use-header">
            <h3>Current delivery</h3>
            <span className="badge success">In progress</span>
          </div>
          {booking.lowBattery && (
            <p role="alert" className="low-battery" data-testid="low-battery">
              {LOW_BATTERY}
            </p>
          )}
          <dl className="use-details">
            <div>
              <dt>
                <Scooter aria-hidden="true" />
                Scooter
              </dt>
              <dd data-testid="use-scooter">{booking.scooterCode}</dd>
            </div>
            <div>
              <dt>
                <Clock aria-hidden="true" />
                Started at
              </dt>
              <dd data-testid="use-started">{lisbonStart(booking.startedAt)}</dd>
            </div>
            <div>
              <dt>
                <MapPin aria-hidden="true" />
                Delivery
              </dt>
              <dd>{booking.deliveryAddress}</dd>
            </div>
          </dl>
          <p className="use-hint">
            <CircleParking aria-hidden="true" />
            Lock the scooter in the parking area of your store, then end the use.
          </p>
          {error && (
            <p role="alert" className="error" data-testid="end-error">
              {error}
            </p>
          )}
          <button type="button" className="end-use" disabled={ending} onClick={endUse}>
            <LockKeyhole aria-hidden="true" />
            {ending ? 'Ending…' : 'End use'}
          </button>
          <ReportProblem
            booking={booking}
            onReported={(reported) => {
              replaced.current += 1
              setBooking(reported)
            }}
          />
        </div>
      )}
    </section>
  )
}
