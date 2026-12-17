import { useEffect, useState } from 'react'
import { flushSync } from 'react-dom'
import { apiFetch, problemMessage, sendJson } from '../api/client'

// The chain manager changes the rules of use for every store (HE-483, API /api/v1/rules): how long
// a reservation holds the scooter (BR5) and the battery level from which a scooter is low (BR8).

const RULES = '/api/v1/rules'
const LOAD_FAILED = 'The rules of use could not be loaded. Try again.'
const NOT_SAVED = 'The rules of use could not be saved. Try again.'
// The limits the API accepts (an assumption of the story, not in the specification).
const LIMITS = {
  validity: { min: 1, max: 60 },
  alertLevel: { min: 1, max: 99 },
}

/** The message of each invalid field, in the order of the form; empty when it can be sent. */
function validate({ validity, alertLevel }) {
  const errors = {}
  if (!isWholeNumberBetween(validity, LIMITS.validity)) {
    errors.validity = `Enter a whole number from ${LIMITS.validity.min} to ${LIMITS.validity.max} minutes.`
  }
  if (!isWholeNumberBetween(alertLevel, LIMITS.alertLevel)) {
    errors.alertLevel = `Enter a whole number from ${LIMITS.alertLevel.min} to ${LIMITS.alertLevel.max} %.`
  }
  return errors
}

function isWholeNumberBetween(text, { min, max }) {
  return /^\d+$/.test(text.trim()) && Number(text) >= min && Number(text) <= max
}

function errorProps(name, errors) {
  return errors[name] ? { 'aria-invalid': true, 'aria-describedby': `rules-${name}-error` } : {}
}

function FieldError({ name, errors }) {
  return errors[name] ? (
    <p id={`rules-${name}-error`} className="error" data-testid={`rules-${name}-error`}>
      {errors[name]}
    </p>
  ) : null
}

export default function RulesOfUsePage({ title }) {
  const [values, setValues] = useState(null)
  const [errors, setErrors] = useState({})
  const [loadError, setLoadError] = useState(null)
  const [failure, setFailure] = useState(null)
  const [saved, setSaved] = useState(false)
  const [busy, setBusy] = useState(false)
  // Each "Try again" changes the key, which reads the rules again.
  const [reads, setReads] = useState(0)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch(RULES)
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          const message = await problemMessage(response, LOAD_FAILED)
          if (current) {
            setLoadError(message)
          }
          return
        }
        const body = await response.json()
        if (current) {
          setValues({
            validity: String(body.reservationValidityMinutes),
            alertLevel: String(body.lowBatteryAlertLevelPercent),
          })
          setLoadError(null)
        }
      } catch {
        if (current) {
          setLoadError(LOAD_FAILED)
        }
      }
    }
    void load()
    return () => {
      current = false
    }
  }, [reads])

  function change(event) {
    if (busy) {
      return
    }
    const { name, value } = event.target
    setValues((current) => ({ ...current, [name]: value }))
    setSaved(false)
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    const form = event.currentTarget
    const invalid = validate(values)
    // Rendered at once, so that the first invalid field has its error when it gets the focus.
    flushSync(() => {
      setErrors(invalid)
      setFailure(null)
      setSaved(false)
    })
    const [firstInvalid] = Object.keys(invalid)
    if (firstInvalid) {
      form.elements.namedItem(firstInvalid).focus()
      return
    }
    setBusy(true)
    try {
      const response = await sendJson(RULES, 'PUT', {
        reservationValidityMinutes: Number(values.validity),
        lowBatteryAlertLevelPercent: Number(values.alertLevel),
      })
      if (response.ok) {
        setSaved(true)
      } else {
        setFailure(await problemMessage(response, NOT_SAVED))
      }
    } catch {
      setFailure(NOT_SAVED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <h2>{title}</h2>
      {loadError && (
        <div className="inline-failure">
          <p role="alert" className="error" data-testid="rules-load-failure">
            {loadError}
          </p>
          <button type="button" onClick={() => setReads((count) => count + 1)} data-testid="rules-retry">
            Try again
          </button>
        </div>
      )}
      {!values && !loadError && <p>Loading the rules of use…</p>}
      {values && (
        <form className="panel stacked-form register-form" onSubmit={submit} noValidate>
          <p>These rules are the same for every store. A reservation already made keeps the validity it had.</p>

          <label htmlFor="rules-validity">Reservation validity (minutes)</label>
          <input
            id="rules-validity"
            name="validity"
            inputMode="numeric"
            autoComplete="off"
            required
            disabled={busy}
            value={values.validity}
            onChange={change}
            data-testid="rules-validity"
            {...errorProps('validity', errors)}
          />
          <FieldError name="validity" errors={errors} />

          <label htmlFor="rules-alertLevel">Low-battery alert level (%)</label>
          <input
            id="rules-alertLevel"
            name="alertLevel"
            inputMode="numeric"
            autoComplete="off"
            required
            disabled={busy}
            value={values.alertLevel}
            onChange={change}
            data-testid="rules-alert-level"
            {...errorProps('alertLevel', errors)}
          />
          <FieldError name="alertLevel" errors={errors} />

          {failure && (
            <p role="alert" className="error" data-testid="rules-failure">
              {failure}
            </p>
          )}
          {saved && (
            <p role="status" data-testid="rules-saved">
              Rules of use saved.
            </p>
          )}
          <button type="submit" disabled={busy} data-testid="rules-submit">
            Save
          </button>
        </form>
      )}
    </section>
  )
}
