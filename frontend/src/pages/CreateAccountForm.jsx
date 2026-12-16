import { useState } from 'react'
import { Plus, UserRoundPlus } from 'lucide-react'
import { problemMessage, sendJson } from '../api/client'
import { useStores } from '../stores'

const CREATE_FAILED = 'The account could not be created. Try again.'

const ROLES = [
  { value: 'COURIER', label: 'Courier' },
  { value: 'TECHNICIAN', label: 'Technician' },
  { value: 'OPERATOR', label: 'Operator' },
  { value: 'CHAIN_MANAGER', label: 'Chain manager' },
  { value: 'ADMIN', label: 'Admin' },
]

/** Couriers and technicians work at one store; the other roles have none (HE-35). */
const ROLES_WITH_STORE = ['COURIER', 'TECHNICIAN']

const EMPTY = { email: '', name: '', role: 'COURIER', storeId: '', password: '' }

/**
 * The admin creates an account (HE-267, API of HE-35): email, name, role, the store for couriers
 * and technicians, and the initial password of its identity. The backend checks every rule; the
 * form shows its refusal and keeps what was typed.
 */
export default function CreateAccountForm({ onCreated }) {
  const [values, setValues] = useState(EMPTY)
  const { stores, error: storesError } = useStores()
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const needsStore = ROLES_WITH_STORE.includes(values.role)

  function set(field) {
    return (event) => setValues((previous) => ({ ...previous, [field]: event.target.value }))
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) {
      return
    }
    setBusy(true)
    setError(null)
    try {
      const response = await sendJson('/api/v1/users', 'POST', {
        email: values.email,
        name: values.name,
        role: values.role,
        storeId: needsStore && values.storeId !== '' ? Number(values.storeId) : null,
        password: values.password,
      })
      if (response.ok) {
        onCreated(await response.json())
        setValues(EMPTY)
      } else if (response.status !== 401) {
        setError(await problemMessage(response, CREATE_FAILED))
      }
    } catch {
      setError(CREATE_FAILED)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form
      onSubmit={submit}
      aria-label="Create account"
      className="panel create-account"
      data-testid="create-account-form"
    >
      <h3>
        <UserRoundPlus aria-hidden="true" />
        Create account
      </h3>
      <div>
        <label htmlFor="new-email">Email</label>
        <input
          id="new-email"
          type="email"
          required
          value={values.email}
          onChange={set('email')}
          data-testid="new-email"
        />
      </div>
      <div>
        <label htmlFor="new-name">Name</label>
        <input id="new-name" type="text" required value={values.name} onChange={set('name')} data-testid="new-name" />
      </div>
      <div>
        <label htmlFor="new-role">Role</label>
        <select id="new-role" required value={values.role} onChange={set('role')} data-testid="new-role">
          {ROLES.map((role) => (
            <option key={role.value} value={role.value}>
              {role.label}
            </option>
          ))}
        </select>
      </div>
      {needsStore && (
        <div>
          <label htmlFor="new-store">Store</label>
          <select id="new-store" required value={values.storeId} onChange={set('storeId')} data-testid="new-store">
            <option value="">Choose a store</option>
            {(stores ?? []).map((store) => (
              <option key={store.id} value={store.id}>
                {store.name}
              </option>
            ))}
          </select>
        </div>
      )}
      <div>
        <label htmlFor="new-password">Initial password</label>
        <input
          id="new-password"
          type="password"
          autoComplete="new-password"
          required
          minLength={8}
          value={values.password}
          onChange={set('password')}
          data-testid="new-password"
        />
      </div>
      <button type="submit" disabled={busy} data-testid="create-account-submit">
        <Plus aria-hidden="true" />
        Create account
      </button>
      {(error || storesError) && (
        <p role="alert" className="error" data-testid="create-account-error">
          {error ?? storesError}
        </p>
      )}
    </form>
  )
}
