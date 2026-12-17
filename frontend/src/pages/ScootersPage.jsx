import { Search, TriangleAlert } from 'lucide-react'
import { PageHeader } from '../components/UI'
import './ScootersPage.css'
import { useEffect, useRef, useState } from 'react'
import { problemMessage, sendJson, apiFetch } from '../api/client'
import ScooterDetails from '../components/ScooterDetails'
import { stateLabel } from '../scooters'
import MaintenanceForm from './MaintenanceForm'
import { dueTime } from '../tickets'

// The operator finds a scooter by its code and changes its state: activates and deactivates it
// (HE-180, API of HE-30), retires it (HE-181, API of HE-37) and sends it to maintenance with a
// ticket (HE-200). There is no endpoint that lists the scooters of a store, so the page works on one
// scooter at a time.

const NOT_FOUND = 'Scooter not found'
const READ_FAILED = 'The scooter could not be read. Try again.'
const CHANGE_FAILED = 'The state could not be changed. Try again.'
const MAINTENANCE_FAILED = 'The scooter could not be sent to maintenance. Try again.'
const STATE_UNKNOWN = 'The current state could not be read. Find the scooter again.'

// The state changes of the operator: the state each one sets, the states it starts from (Product
// Specification, 3.3; the backend checks them again) and what its button says when it is disabled.
// The ones with `asks` ask the operator something first: retiring cannot be undone, so it is
// confirmed; a scooter goes to maintenance with a reason.
const STATE_ACTIONS = [
  {
    label: 'Activate',
    target: 'AVAILABLE',
    from: ['INACTIVE'],
    testId: 'scooter-activate',
    hint: 'Only an inactive scooter can be activated.',
  },
  {
    label: 'Deactivate',
    target: 'INACTIVE',
    from: ['AVAILABLE', 'MAINTENANCE'],
    testId: 'scooter-deactivate',
    hint: 'Only an available scooter or one in maintenance can be deactivated.',
  },
  {
    label: 'Retire',
    target: 'RETIRED',
    from: ['INACTIVE'],
    testId: 'scooter-retire',
    asks: true,
    hint: 'Only an inactive scooter can be retired.',
  },
  {
    label: 'Send to maintenance',
    target: 'MAINTENANCE',
    from: ['AVAILABLE'],
    testId: 'scooter-maintenance',
    asks: true,
    hint: 'Only an available scooter can be sent to maintenance.',
  },
]

function scooterPath(code) {
  return `/api/v1/scooters/${encodeURIComponent(code)}`
}

/** Reads a scooter: { scooter } when found, { message } otherwise. */
async function readScooter(code) {
  try {
    const response = await apiFetch(scooterPath(code))
    if (response.ok) {
      return { scooter: await response.json() }
    }
    return { message: response.status === 404 ? NOT_FOUND : await problemMessage(response, READ_FAILED) }
  } catch {
    return { message: READ_FAILED }
  }
}

/**
 * The names of the stores by id (GET /api/v1/stores). Empty when they cannot be read: the store is
 * then shown by its id.
 */
function useStoreNames() {
  const [names, setNames] = useState(new Map())
  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/stores')
        if (response.ok) {
          const list = await response.json()
          if (current) {
            setNames(new Map(list.map(({ id, name }) => [id, name])))
          }
        }
      } catch {
        // the store is shown by its id
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [])
  return names
}

export default function ScootersPage({ title }) {
  const storeNames = useStoreNames()
  const [code, setCode] = useState('')
  const [codeError, setCodeError] = useState(null)
  const [scooter, setScooter] = useState(null)
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)
  // The target of the state change that is asking the operator something, if any: RETIRED (the
  // confirmation is open) or MAINTENANCE (the form is open).
  const [asking, setAsking] = useState(null)
  // Counts the times the operator cancelled what was asked: the focus then goes back to the button
  // that opened it.
  const [cancelled, setCancelled] = useState(0)
  const openerRef = useRef(null)
  const [notice, setNotice] = useState(null)
  // Counts the finished changes: after each one the focus moves to its result (the notice or the
  // error), since the button that was clicked is disabled while the change runs.
  const [changes, setChanges] = useState(0)
  const noticeRef = useRef(null)
  const messageRef = useRef(null)

  useEffect(() => {
    if (changes > 0) {
      const result = noticeRef.current ?? messageRef.current
      result?.focus()
    }
  }, [changes])

  useEffect(() => {
    if (cancelled > 0) {
      openerRef.current?.focus()
    }
  }, [cancelled])

  async function find(event) {
    event.preventDefault()
    const wanted = code.trim()
    if (!wanted) {
      setCodeError('Enter the code of the scooter.')
      return
    }
    setCodeError(null)
    setMessage(null)
    setAsking(null)
    setNotice(null)
    setBusy(true)
    const result = await readScooter(wanted)
    setScooter(result.scooter ?? null)
    setMessage(result.message ?? null)
    setBusy(false)
  }

  /**
   * Asks the API for a change of the scooter: `send` makes the request and `done` shows its answer.
   * A refused change (409) shows why and reads the scooter again. A failure that can be tried again,
   * such as a 409 that finds the scooter in the same state, leaves the maintenance form open.
   */
  async function change(send, done, failed) {
    if (busy) {
      return
    }
    setMessage(null)
    setNotice(null)
    setBusy(true)
    try {
      const response = await send()
      if (response.ok) {
        done(await response.json())
        setAsking(null)
      } else if (response.status === 404) {
        setScooter(null)
        setMessage(NOT_FOUND)
        setAsking(null)
      } else {
        const refused = await problemMessage(response, failed)
        setMessage(refused)
        if (response.status === 409) {
          const current = await readScooter(scooter.code)
          if (current.scooter) {
            setScooter(current.scooter)
          } else {
            setMessage(`${refused} ${STATE_UNKNOWN}`)
          }
          if (current.scooter?.state !== scooter.state) {
            setAsking(null)
          }
        }
      }
    } catch {
      setMessage(failed)
    } finally {
      setBusy(false)
      setChanges((count) => count + 1)
    }
  }

  function changeState(state) {
    setAsking(null)
    return change(
      () => sendJson(scooterPath(scooter.code), 'PATCH', { state }),
      (changed) => {
        setScooter(changed)
        setNotice(`Scooter ${changed.code} is now ${stateLabel(changed.state)}.`)
      },
      CHANGE_FAILED,
    )
  }

  function sendToMaintenance(reason) {
    return change(
      () => sendJson('/api/v1/maintenance-tickets', 'POST', { scooterCode: scooter.code, reason }),
      ({ id, scooterCode, dueAt }) => {
        // The answer is the ticket, not the scooter: creating it is what changes the state.
        setScooter({ ...scooter, state: 'MAINTENANCE' })
        const due = dueTime(dueAt)
        setNotice(`Scooter ${scooterCode} is now in maintenance. Ticket ${id} is due ${due}.`)
      },
      MAINTENANCE_FAILED,
    )
  }

  const canRetire = scooter?.state === 'INACTIVE'

  function ask(event, target) {
    openerRef.current = event.currentTarget
    setAsking(target)
  }

  function cancel() {
    setAsking(null)
    setMessage(null)
    setCancelled((count) => count + 1)
  }

  /** Escape cancels; Tab and Shift+Tab stay on the buttons of the confirmation, which is modal. */
  function confirmationKeyDown(event) {
    if (event.key === 'Escape') {
      cancel()
    } else if (event.key === 'Tab') {
      const buttons = [...event.currentTarget.querySelectorAll('button:not(:disabled)')]
      const [edge, next] = event.shiftKey ? [buttons[0], buttons.at(-1)] : [buttons.at(-1), buttons[0]]
      if (event.target === edge) {
        event.preventDefault()
        next.focus()
      }
    }
  }

  return (
    <section>
      <PageHeader
        title={title}
        description="Look up a scooter to check its store, change its state or request maintenance."
        illustrated
      />
      <form className="panel find-scooter" onSubmit={find} noValidate>
        <div>
          <label htmlFor="find-code">Scooter code</label>
          <input
            id="find-code"
            required
            autoComplete="off"
            value={code}
            onChange={(event) => setCode(event.target.value)}
            data-testid="find-code"
            {...(codeError ? { 'aria-invalid': true, 'aria-describedby': 'find-code-error' } : {})}
          />
        </div>
        <button type="submit" disabled={busy} data-testid="find-submit">
          <Search aria-hidden="true" />
          Find
        </button>
        {codeError && (
          <p id="find-code-error" className="error" data-testid="find-code-error">
            {codeError}
          </p>
        )}
      </form>

      {message && (
        <p role="alert" className="error" tabIndex={-1} ref={messageRef} data-testid="scooter-message">
          {message}
        </p>
      )}

      {scooter && (
        <section className="panel scooter-record" aria-label={`Scooter ${scooter.code}`} data-testid="scooter">
          <ScooterDetails scooter={scooter} storeName={storeNames.get(scooter.storeId)} />
          {notice && (
            <p role="status" className="notice" tabIndex={-1} ref={noticeRef} data-testid="scooter-notice">
              {notice}
            </p>
          )}
          {scooter.state !== 'RETIRED' && (
            // A button the current state does not allow is disabled and says why, in a hint below the
            // buttons tied to it with aria-describedby.
            <div className="actions">
              {STATE_ACTIONS.map(({ label, target, from, testId, asks }) => (
                <button
                  key={target}
                  className={target === 'RETIRED' ? 'destructive' : target === 'AVAILABLE' ? undefined : 'secondary'}
                  type="button"
                  disabled={busy || asking !== null || !from.includes(scooter.state)}
                  aria-describedby={from.includes(scooter.state) ? undefined : `${testId}-hint`}
                  onClick={(event) => (asks ? ask(event, target) : changeState(target))}
                  data-testid={testId}
                >
                  {label}
                </button>
              ))}
              {STATE_ACTIONS.filter(({ from }) => !from.includes(scooter.state)).map(({ hint, testId }) => (
                <p key={testId} id={`${testId}-hint`} className="hint" data-testid={`${testId}-hint`}>
                  {hint}
                </p>
              ))}
            </div>
          )}
          {asking === 'RETIRED' && canRetire && (
            // Retiring cannot be undone, so the operator confirms it with the scooter's code in view.
            // It is modal: the state buttons are disabled while it is open and the focus stays in it.
            // The focus starts on Cancel, the safe choice; Escape cancels too, and the focus goes
            // back to Retire.
            <div
              role="alertdialog"
              aria-modal="true"
              aria-labelledby="retire-title"
              aria-describedby="retire-text"
              className="confirmation"
              data-testid="retire-confirmation"
              onKeyDown={confirmationKeyDown}
            >
              <TriangleAlert aria-hidden="true" />
              <h3 id="retire-title">Retire scooter {scooter.code}?</h3>
              <p id="retire-text">This cannot be undone: a retired scooter never changes state again.</p>
              <div className="actions">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => changeState('RETIRED')}
                  className="destructive"
                  data-testid="retire-confirm"
                >
                  Yes, retire {scooter.code}
                </button>
                <button type="button" autoFocus onClick={cancel} className="secondary" data-testid="retire-cancel">
                  Cancel
                </button>
              </div>
            </div>
          )}
          {asking === 'MAINTENANCE' && <MaintenanceForm busy={busy} onSend={sendToMaintenance} onCancel={cancel} />}
        </section>
      )}
    </section>
  )
}
