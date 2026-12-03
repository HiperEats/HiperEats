import { useState } from 'react'
import { problemMessage, sendJson } from '../api/client'
import ScooterDetails from '../components/ScooterDetails'
import { SCOOTER_TYPES } from '../scooters'

// The operator registers a scooter at a store (HE-179, API of HE-29). The store is given by its id
// until there is an endpoint that lists the stores.

const EMPTY = { code: '', type: '', storeId: '' }
const NOT_REGISTERED = 'The scooter could not be registered. Try again.'
// The format the API accepts (RegisterScooterRequest): it is part of the scooter's URL.
const CODE_FORMAT = /^[A-Za-z0-9-]{1,32}$/
const STORE_ID_FORMAT = /^[1-9]\d*$/

/** The message of each invalid field, by field; empty when the form can be sent. */
function validate({ code, type, storeId }) {
  const errors = {}
  if (!code) {
    errors.code = 'Enter the code.'
  } else if (!CODE_FORMAT.test(code)) {
    errors.code = 'Use 1 to 32 letters, digits or hyphens.'
  }
  if (!type) {
    errors.type = 'Choose the type.'
  }
  if (!STORE_ID_FORMAT.test(storeId)) {
    errors.storeId = 'Enter the id of the store, a whole number from 1.'
  }
  return errors
}

/** The attributes that tie a field to its error message, when it has one. */
function errorProps(name, errors) {
  return errors[name]
    ? { 'aria-invalid': true, 'aria-describedby': `register-${name}-error` }
    : {}
}

function FieldError({ name, errors }) {
  return errors[name]
    ? <p id={`register-${name}-error`} className="error" data-testid={`register-${name}-error`}>{errors[name]}</p>
    : null
}

export default function RegisterScooterPage({ title }) {
  const [values, setValues] = useState(EMPTY)
  const [errors, setErrors] = useState({})
  const [failure, setFailure] = useState(null)
  const [registered, setRegistered] = useState(null)
  const [busy, setBusy] = useState(false)

  function change(event) {
    const { name, value } = event.target
    setValues((current) => ({ ...current, [name]: value }))
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    const scooter = { ...values, code: values.code.trim() }
    const invalid = validate(scooter)
    setErrors(invalid)
    setFailure(null)
    setRegistered(null)
    if (Object.keys(invalid).length > 0) {
      return
    }
    setBusy(true)
    try {
      const response = await sendJson('/api/v1/scooters', 'POST', { ...scooter, storeId: Number(scooter.storeId) })
      if (response.ok) {
        setRegistered(await response.json())
        setValues(EMPTY)
      } else {
        setFailure(await problemMessage(response, NOT_REGISTERED))
      }
    } catch {
      setFailure(NOT_REGISTERED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <h2>{title}</h2>
      <form className="stacked-form" onSubmit={submit} noValidate>
        <label htmlFor="register-code">Code</label>
        <input id="register-code" name="code" required autoComplete="off" value={values.code} onChange={change}
               data-testid="register-code" {...errorProps('code', errors)} />
        <FieldError name="code" errors={errors} />

        <label htmlFor="register-type">Type</label>
        <select id="register-type" name="type" required value={values.type} onChange={change}
                data-testid="register-type" {...errorProps('type', errors)}>
          <option value="">Choose a type</option>
          {SCOOTER_TYPES.map(({ value, label }) => <option key={value} value={value}>{label}</option>)}
        </select>
        <FieldError name="type" errors={errors} />

        <label htmlFor="register-storeId">Store id</label>
        <input id="register-storeId" name="storeId" type="number" min="1" step="1" inputMode="numeric" required
               value={values.storeId} onChange={change} data-testid="register-store" {...errorProps('storeId', errors)} />
        <FieldError name="storeId" errors={errors} />

        {failure && <p role="alert" className="error" data-testid="register-failure">{failure}</p>}
        <button type="submit" disabled={busy} data-testid="register-submit">Register</button>
      </form>

      {registered && (
        <section aria-labelledby="registered-heading">
          <h3 id="registered-heading">Scooter registered</h3>
          <ScooterDetails scooter={registered} testId="registered-scooter" />
        </section>
      )}
    </section>
  )
}
