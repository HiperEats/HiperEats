import { PlusCircle, CircleCheck } from 'lucide-react'
import { PageHeader } from '../components/UI'
import './ScootersPage.css'
import { useState } from 'react'
import { flushSync } from 'react-dom'
import { problemMessage, sendJson } from '../api/client'
import ScooterDetails from '../components/ScooterDetails'
import { SCOOTER_TYPES } from '../scooters'
import { useStores } from '../stores'

// The operator registers a scooter at a store (HE-179, API of HE-29), chosen from the list of
// stores (GET /api/v1/stores, HE-267).

const EMPTY = { code: '', type: '', storeId: '' }
const NOT_REGISTERED = 'The scooter could not be registered. Try again.'
const NO_STORES = 'There are no stores to register a scooter at.'
// The format the API accepts (RegisterScooterRequest): it is part of the scooter's URL.
const CODE_FORMAT = /^[A-Za-z0-9-]{1,32}$/

/** The message of each invalid field, by field in the order of the form; empty when it can be sent. */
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
  if (!storeId) {
    errors.storeId = 'Choose the store.'
  }
  return errors
}

/** The attributes that tie a field to its error message, when it has one. */
function errorProps(name, errors) {
  return errors[name] ? { 'aria-invalid': true, 'aria-describedby': `register-${name}-error` } : {}
}

function FieldError({ name, errors }) {
  return errors[name] ? (
    <p id={`register-${name}-error`} className="error" data-testid={`register-${name}-error`}>
      {errors[name]}
    </p>
  ) : null
}

export default function RegisterScooterPage({ title }) {
  const [values, setValues] = useState(EMPTY)
  const [errors, setErrors] = useState({})
  const [failure, setFailure] = useState(null)
  const [registered, setRegistered] = useState(null)
  const [busy, setBusy] = useState(false)
  const { stores, error: storesError, reload: reloadStores } = useStores()

  function change(event) {
    const { name, value } = event.target
    setValues((current) => ({ ...current, [name]: value }))
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    const form = event.currentTarget
    const scooter = { ...values, code: values.code.trim() }
    const invalid = validate(scooter)
    // Rendered at once, so that the first invalid field has its error when it gets the focus, and
    // a screen reader reads the two together.
    flushSync(() => {
      setErrors(invalid)
      setFailure(null)
      setRegistered(null)
    })
    const [firstInvalid] = Object.keys(invalid)
    if (firstInvalid) {
      form.elements.namedItem(firstInvalid).focus()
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
      <PageHeader title={title} description="Add a scooter to a store. New scooters start inactive." />
      <form className="panel stacked-form register-form" onSubmit={submit} noValidate>
        <label htmlFor="register-code">Code</label>
        <input
          id="register-code"
          name="code"
          required
          autoComplete="off"
          value={values.code}
          onChange={change}
          data-testid="register-code"
          {...errorProps('code', errors)}
        />
        <FieldError name="code" errors={errors} />

        <label htmlFor="register-type">Type</label>
        <select
          id="register-type"
          name="type"
          required
          value={values.type}
          onChange={change}
          data-testid="register-type"
          {...errorProps('type', errors)}
        >
          <option value="">Choose a type</option>
          {SCOOTER_TYPES.map(({ value, label }) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
        <FieldError name="type" errors={errors} />

        <label htmlFor="register-storeId">Store</label>
        <select
          id="register-storeId"
          name="storeId"
          required
          value={values.storeId}
          onChange={change}
          data-testid="register-store"
          {...errorProps('storeId', errors)}
        >
          <option value="">Choose a store</option>
          {(stores ?? []).map((store) => (
            <option key={store.id} value={store.id}>
              {store.name}
            </option>
          ))}
        </select>
        <FieldError name="storeId" errors={errors} />
        {storesError && (
          <div className="inline-failure">
            <p role="alert" className="error" data-testid="register-stores-failure">
              {storesError}
            </p>
            <button type="button" onClick={reloadStores} data-testid="register-stores-retry">
              Try again
            </button>
          </div>
        )}
        {stores?.length === 0 && <p data-testid="register-no-stores">{NO_STORES}</p>}

        {failure && (
          <p role="alert" className="error" data-testid="register-failure">
            {failure}
          </p>
        )}
        <button type="submit" disabled={busy} data-testid="register-submit">
          <PlusCircle aria-hidden="true" />
          Register
        </button>
      </form>

      {registered && (
        <section className="panel scooter-record" aria-labelledby="registered-heading">
          <h3 id="registered-heading">
            <CircleCheck aria-hidden="true" />
            Scooter registered
          </h3>
          <ScooterDetails
            scooter={registered}
            testId="registered-scooter"
            storeName={stores?.find((store) => store.id === registered.storeId)?.name}
          />
        </section>
      )}
    </section>
  )
}
