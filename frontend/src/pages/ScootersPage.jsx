import { useEffect, useRef, useState } from 'react'
import { problemMessage, sendJson, apiFetch } from '../api/client'
import ScooterDetails from '../components/ScooterDetails'
import { stateLabel } from '../scooters'

// The operator finds a scooter by its code and changes its state: activates and deactivates it
// (HE-180, API of HE-30) and retires it (HE-181, API of HE-37). There is no endpoint that lists
// the scooters of a store, so the page works on one scooter at a time.

const NOT_FOUND = 'Scooter not found'
const READ_FAILED = 'The scooter could not be read. Try again.'
const CHANGE_FAILED = 'The state could not be changed. Try again.'
const STATE_UNKNOWN = 'The current state could not be read. Find the scooter again.'

// The state changes of the operator: the state each one sets, the states it starts from (Product
// Specification, 3.3; the backend checks them again) and what its button says when it is disabled.
// Retiring cannot be undone, so it is confirmed first.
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
    confirm: true,
    hint: 'Only an inactive scooter can be retired.',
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
  const [confirmingRetire, setConfirmingRetire] = useState(false)
  // Counts the times the operator closed the retire confirmation without retiring: the focus then
  // goes back to Retire, where it was before the confirmation opened.
  const [retireCancelled, setRetireCancelled] = useState(0)
  const retireRef = useRef(null)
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
    if (retireCancelled > 0) {
      retireRef.current?.focus()
    }
  }, [retireCancelled])

  async function find(event) {
    event.preventDefault()
    const wanted = code.trim()
    if (!wanted) {
      setCodeError('Enter the code of the scooter.')
      return
    }
    setCodeError(null)
    setMessage(null)
    setConfirmingRetire(false)
    setNotice(null)
    setBusy(true)
    const result = await readScooter(wanted)
    setScooter(result.scooter ?? null)
    setMessage(result.message ?? null)
    setBusy(false)
  }

  /** Asks the API for the new state; a refused change shows why and reads the scooter again. */
  async function changeState(state) {
    if (busy) {
      return
    }
    setMessage(null)
    setConfirmingRetire(false)
    setNotice(null)
    setBusy(true)
    try {
      const response = await sendJson(scooterPath(scooter.code), 'PATCH', { state })
      if (response.ok) {
        const changed = await response.json()
        setScooter(changed)
        setNotice(`Scooter ${changed.code} is now ${stateLabel(changed.state)}.`)
      } else if (response.status === 404) {
        setScooter(null)
        setMessage(NOT_FOUND)
      } else {
        const refused = await problemMessage(response, CHANGE_FAILED)
        setMessage(refused)
        if (response.status === 409) {
          const current = await readScooter(scooter.code)
          if (current.scooter) {
            setScooter(current.scooter)
          } else {
            setMessage(`${refused} ${STATE_UNKNOWN}`)
          }
        }
      }
    } catch {
      setMessage(CHANGE_FAILED)
    } finally {
      setBusy(false)
      setChanges((count) => count + 1)
    }
  }

  const canRetire = scooter?.state === 'INACTIVE'

  function cancelRetire() {
    setConfirmingRetire(false)
    setRetireCancelled((count) => count + 1)
  }

  /** Escape cancels; Tab and Shift+Tab stay on the buttons of the confirmation, which is modal. */
  function confirmationKeyDown(event) {
    if (event.key === 'Escape') {
      cancelRetire()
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
      <h2>{title}</h2>
      <form className="inline-form" onSubmit={find} noValidate>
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
        <button type="submit" disabled={busy} data-testid="find-submit">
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
        <section aria-label={`Scooter ${scooter.code}`} data-testid="scooter">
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
              {STATE_ACTIONS.map(({ label, target, from, testId, confirm }) => (
                <button
                  key={target}
                  type="button"
                  ref={confirm ? retireRef : undefined}
                  disabled={busy || confirmingRetire || !from.includes(scooter.state)}
                  aria-describedby={from.includes(scooter.state) ? undefined : `${testId}-hint`}
                  onClick={() => (confirm ? setConfirmingRetire(true) : changeState(target))}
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
          {confirmingRetire && canRetire && (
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
              <h3 id="retire-title">Retire scooter {scooter.code}?</h3>
              <p id="retire-text">This cannot be undone: a retired scooter never changes state again.</p>
              <div className="actions">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => changeState('RETIRED')}
                  data-testid="retire-confirm"
                >
                  Yes, retire {scooter.code}
                </button>
                <button type="button" autoFocus onClick={cancelRetire} data-testid="retire-cancel">
                  Cancel
                </button>
              </div>
            </div>
          )}
        </section>
      )}
    </section>
  )
}
