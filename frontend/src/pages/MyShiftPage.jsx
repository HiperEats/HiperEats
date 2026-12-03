import { useEffect, useState } from 'react'
import { apiFetch } from '../api/client'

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
 * The courier's shifts of today (HE-214, BR3): each with its start and end in Lisbon time, and
 * whether the courier is on shift now. Shifts are loaded as data, so the page only shows them.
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
    <section>
      <h2>{title}</h2>
      {error && <p role="alert" className="error" data-testid="shift-error">{error}</p>}
      {today === null && !error && <p>Loading your shift…</p>}
      {today !== null && today.shifts.length === 0 && (
        <p data-testid="no-shift">You have no shift today.</p>
      )}
      {today !== null && today.shifts.length > 0 && (
        <>
          <p role="status" data-testid="on-shift">
            {today.onShift ? 'You are on shift now.' : 'You are not on shift now.'}
          </p>
          <ul aria-label="Shifts today" data-testid="shifts">
            {today.shifts.map((shift) => (
              <li key={shift.startsAt}>{`${lisbonTime(shift.startsAt)}–${lisbonTime(shift.endsAt)}`}</li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}
