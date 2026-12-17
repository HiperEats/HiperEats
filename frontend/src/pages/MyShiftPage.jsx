import { useEffect, useState } from 'react'
import { CalendarDays, CalendarOff } from 'lucide-react'
import { PageHeader } from '../components/UI'
import { apiFetch } from '../api/client'
import './MyShiftPage.css'

const LOAD_FAILED = 'Your shift could not be loaded. Try again.'

/** Times of the platform, Europe/Lisbon, whatever the zone of the browser. */
const LISBON_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

function lisbonTime(isoDateTime) {
  return LISBON_TIME.format(new Date(isoDateTime))
}

/**
 * Today's date from the API ("2026-12-03"), as "Thursday, 3 December". It is a calendar date, not a
 * moment: it is read and written in UTC so that the time zone of the browser cannot move it a day.
 */
const DATE_PARTS = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'UTC',
  weekday: 'long',
  day: 'numeric',
  month: 'long',
})

function longDate(isoDate) {
  const parts = Object.fromEntries(
    DATE_PARTS.formatToParts(new Date(`${isoDate}T00:00:00Z`)).map((part) => [part.type, part.value]),
  )
  return `${parts.weekday}, ${parts.day} ${parts.month}`
}

/** The tag shown next to a shift: in progress or over; a shift still to come has none. */
const TAGS = { CURRENT: 'Now', PAST: 'Over' }

function ShiftSummary({ today }) {
  const next = today.shifts.find((shift) => shift.status === 'UPCOMING')
  return (
    <div className="shift-summary">
      <h3>
        <CalendarDays aria-hidden="true" />
        {longDate(today.date)}
      </h3>
      <p role="status" data-testid="on-shift" className={`badge ${today.onShift ? 'success' : ''}`}>
        {today.onShift ? 'On shift now' : 'Off shift'}
      </p>
      {!today.onShift && next && <p className="shift-hint">{`Next shift at ${lisbonTime(next.startsAt)}`}</p>}
      {!today.onShift && !next && <p className="shift-hint">Today's shifts are over.</p>}
    </div>
  )
}

/**
 * The courier's shifts of today (HE-214, BR3): today's date, whether the courier is on shift now
 * (and else when the next shift starts), and each shift with its start and end in Lisbon time,
 * marked when it is in progress or over. Shifts are loaded as data, so the page only shows them;
 * the status of each comes from the API, which uses the platform clock.
 */
export default function MyShiftPage({ title }) {
  const [today, setToday] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/couriers/me/shift')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const body = await response.json()
        if (current) {
          setToday(body)
        }
      } catch {
        if (current) {
          setError(LOAD_FAILED)
        }
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])

  return (
    <section className="my-shift">
      <PageHeader title={title} description="Today’s schedule in Lisbon time." />
      {error && (
        <p role="alert" className="error" data-testid="shift-error">
          {error}
        </p>
      )}
      {today === null && !error && <p>Loading your shift…</p>}
      {today !== null && today.shifts.length === 0 && (
        <div className="panel shift-summary">
          <h3>
            <CalendarOff aria-hidden="true" />
            {longDate(today.date)}
          </h3>
          <p className="hint" data-testid="no-shift">
            You have no shift today.
          </p>
        </div>
      )}
      {today !== null && today.shifts.length > 0 && (
        <div className="panel">
          <ShiftSummary today={today} />
          <ul aria-label="Shifts today" className="shift-list" data-testid="shifts">
            {today.shifts.map((shift) => (
              <li key={shift.startsAt} className={`shift-card shift-${shift.status.toLowerCase()}`}>
                <span className="shift-time" data-testid="shift-time">
                  {`${lisbonTime(shift.startsAt)}–${lisbonTime(shift.endsAt)}`}
                </span>
                {TAGS[shift.status] && <span className="badge shift-tag">{TAGS[shift.status]}</span>}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}
