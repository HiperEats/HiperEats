import { useState } from 'react'
import { flushSync } from 'react-dom'
import { problemMessage, sendJson } from '../api/client'

// The operator registers a store of the chain with its address, location and fleet capacity
// (HE-859); its scooters can then be registered up to that capacity (BR13).

const EMPTY = { name: '', address: '', latitude: '', longitude: '', fleetCapacity: '' }
const NOT_REGISTERED = 'The store could not be registered. Try again.'
// The limits the API accepts (NewStore).
const MAX_NAME = 100
const MAX_ADDRESS = 200

// Plain decimal numbers only (digits, with an optional dot: "40", "40.5", "40." and ".5"):
// Number() would also take "0x10" or "1e1".
const DECIMAL = /^[+-]?(\d+\.?\d*|\.\d+)$/
const WHOLE = /^\d+$/
// The largest capacity the API reads (a Java int).
const MAX_CAPACITY = 2147483647

function inRange(text, limit) {
  return DECIMAL.test(text.trim()) && Math.abs(Number(text)) <= limit
}

function isCapacity(text) {
  const value = Number(text)
  return WHOLE.test(text.trim()) && value >= 1 && value <= MAX_CAPACITY
}

/** The message of each invalid field, by field in the order of the form; empty when it can be sent. */
function validate({ name, address, latitude, longitude, fleetCapacity }) {
  const errors = {}
  if (!name) {
    errors.name = 'Enter the name.'
  }
  if (!address) {
    errors.address = 'Enter the address.'
  }
  if (!inRange(latitude, 90)) {
    errors.latitude = 'Enter a latitude from -90 to 90.'
  }
  if (!inRange(longitude, 180)) {
    errors.longitude = 'Enter a longitude from -180 to 180.'
  }
  if (!isCapacity(fleetCapacity)) {
    errors.fleetCapacity = 'Enter a whole number of at least 1.'
  }
  return errors
}

/** The attributes that tie a field to its error message, when it has one. */
function errorProps(name, errors) {
  return errors[name] ? { 'aria-invalid': true, 'aria-describedby': `store-${name}-error` } : {}
}

function Field({ name, label, errors, ...input }) {
  return (
    <>
      <label htmlFor={`store-${name}`}>{label}</label>
      <input
        id={`store-${name}`}
        name={name}
        required
        data-testid={`store-${name}`}
        {...input}
        {...errorProps(name, errors)}
      />
      {errors[name] && (
        <p id={`store-${name}-error`} className="error" data-testid={`store-${name}-error`}>
          {errors[name]}
        </p>
      )}
    </>
  )
}

export default function RegisterStorePage({ title }) {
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
    const form = event.currentTarget
    const store = { ...values, name: values.name.trim(), address: values.address.trim() }
    const invalid = validate(store)
    // Rendered at once, so that the first invalid field has its error when it gets the focus.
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
      const response = await sendJson('/api/v1/stores', 'POST', {
        name: store.name,
        address: store.address,
        latitude: Number(store.latitude),
        longitude: Number(store.longitude),
        fleetCapacity: Number(store.fleetCapacity),
      })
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
      <form className="panel stacked-form register-form" onSubmit={submit} noValidate>
        <Field
          name="name"
          label="Name"
          maxLength={MAX_NAME}
          autoComplete="off"
          value={values.name}
          onChange={change}
          errors={errors}
        />
        <Field
          name="address"
          label="Address"
          maxLength={MAX_ADDRESS}
          autoComplete="street-address"
          value={values.address}
          onChange={change}
          errors={errors}
        />
        <Field
          name="latitude"
          label="Latitude"
          inputMode="decimal"
          value={values.latitude}
          onChange={change}
          errors={errors}
        />
        <Field
          name="longitude"
          label="Longitude"
          inputMode="decimal"
          value={values.longitude}
          onChange={change}
          errors={errors}
        />
        <Field
          name="fleetCapacity"
          label="Fleet capacity"
          inputMode="numeric"
          value={values.fleetCapacity}
          onChange={change}
          errors={errors}
        />

        {failure && (
          <p role="alert" className="error" data-testid="store-failure">
            {failure}
          </p>
        )}
        <button type="submit" disabled={busy} data-testid="store-submit">
          Register
        </button>
      </form>

      {registered && (
        <section className="panel scooter-record" role="status" aria-labelledby="registered-store-heading">
          <h3 id="registered-store-heading">Store registered</h3>
          <dl className="scooter-details" data-testid="registered-store">
            <div>
              <dt>Name</dt>
              <dd>{registered.name}</dd>
            </div>
            <div>
              <dt>Address</dt>
              <dd>{registered.address}</dd>
            </div>
            <div>
              <dt>Location</dt>
              <dd>
                {registered.latitude}, {registered.longitude}
              </dd>
            </div>
            <div>
              <dt>Fleet capacity</dt>
              <dd>{registered.fleetCapacity}</dd>
            </div>
          </dl>
        </section>
      )}
    </section>
  )
}
