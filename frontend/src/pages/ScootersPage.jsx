import { useEffect, useState } from 'react'
import { problemMessage, sendJson, apiFetch } from '../api/client'
import ScooterDetails from '../components/ScooterDetails'

// The operator finds a scooter by its code and changes its state: activates and deactivates it
// (HE-180, API of HE-30) and retires it (HE-181, API of HE-37). There is no endpoint that lists
// the scooters of a store, so the page works on one scooter at a time.

const NOT_FOUND = 'Scooter not found'
const READ_FAILED = 'The scooter could not be read. Try again.'
const CHANGE_FAILED = 'The state could not be changed. Try again.'

// The states each change starts from (Product Specification, 3.3); the backend checks them again.
const CAN_ACTIVATE = ['INACTIVE']
const CAN_DEACTIVATE = ['AVAILABLE', 'MAINTENANCE']
const CAN_RETIRE = ['INACTIVE']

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
    setBusy(true)
    try {
      const response = await sendJson(scooterPath(scooter.code), 'PATCH', { state })
      if (response.ok) {
        setScooter(await response.json())
      } else if (response.status === 404) {
        setScooter(null)
        setMessage(NOT_FOUND)
      } else {
        setMessage(await problemMessage(response, CHANGE_FAILED))
        if (response.status === 409) {
          const current = await readScooter(scooter.code)
          if (current.scooter) {
            setScooter(current.scooter)
          }
        }
      }
    } catch {
      setMessage(CHANGE_FAILED)
    } finally {
      setBusy(false)
    }
  }

  const canRetire = CAN_RETIRE.includes(scooter?.state)

  return (
    <section>
      <h2>{title}</h2>
      <form className="inline-form" onSubmit={find} noValidate>
        <label htmlFor="find-code">Scooter code</label>
        <input id="find-code" required autoComplete="off" value={code} onChange={(event) => setCode(event.target.value)}
               data-testid="find-code"
               {...(codeError ? { 'aria-invalid': true, 'aria-describedby': 'find-code-error' } : {})} />
        <button type="submit" disabled={busy} data-testid="find-submit">Find</button>
        {codeError && <p id="find-code-error" className="error" data-testid="find-code-error">{codeError}</p>}
      </form>

      {message && <p role="alert" className="error" data-testid="scooter-message">{message}</p>}

      {scooter && (
        <section aria-label={`Scooter ${scooter.code}`} data-testid="scooter">
          <ScooterDetails scooter={scooter} storeName={storeNames.get(scooter.storeId)} />
          {scooter.state !== 'RETIRED' && (
            <div className="actions">
              <button type="button" disabled={busy || !CAN_ACTIVATE.includes(scooter.state)}
                      onClick={() => changeState('AVAILABLE')} data-testid="scooter-activate">Activate</button>
              <button type="button" disabled={busy || !CAN_DEACTIVATE.includes(scooter.state)}
                      onClick={() => changeState('INACTIVE')} data-testid="scooter-deactivate">Deactivate</button>
              <button type="button" disabled={busy || !canRetire}
                      aria-describedby={canRetire ? undefined : 'retire-hint'}
                      onClick={() => setConfirmingRetire(true)} data-testid="scooter-retire">Retire</button>
              {!canRetire && <p id="retire-hint" className="hint">Only an inactive scooter can be retired.</p>}
            </div>
          )}
          {confirmingRetire && canRetire && (
            // Retiring cannot be undone, so the operator confirms it with the scooter's code in view.
            // The focus starts on Cancel, the safe choice, and Escape cancels too.
            <div role="alertdialog" aria-labelledby="retire-title" aria-describedby="retire-text"
                 className="confirmation" data-testid="retire-confirmation"
                 onKeyDown={(event) => event.key === 'Escape' && setConfirmingRetire(false)}>
              <h3 id="retire-title">Retire scooter {scooter.code}?</h3>
              <p id="retire-text">This cannot be undone: a retired scooter never changes state again.</p>
              <div className="actions">
                <button type="button" disabled={busy} onClick={() => changeState('RETIRED')}
                        data-testid="retire-confirm">Yes, retire {scooter.code}</button>
                <button type="button" autoFocus onClick={() => setConfirmingRetire(false)}
                        data-testid="retire-cancel">Cancel</button>
              </div>
            </div>
          )}
        </section>
      )}
    </section>
  )
}
