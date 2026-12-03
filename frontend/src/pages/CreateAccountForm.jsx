import { useEffect, useState } from 'react'
import { apiFetch, problemMessage, sendJson } from '../api/client'

const CREATE_FAILED = 'The account could not be created. Try again.'
const STORES_FAILED = 'The stores could not be loaded.'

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
  const [stores, setStores] = useState([])
  const [storesError, setStoresError] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let current = true
    async function loadStores() {
      try {
        const response = await apiFetch('/api/v1/stores')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(STORES_FAILED)
        }
        const list = await response.json()
        if (current) {
          setStores(list)
        }
      } catch {
        if (current) {
          setStoresError(STORES_FAILED)
        }
      }
    }
    void loadStores()
    return () => {
      current = false
    }
  }, [])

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
    <form onSubmit={submit} aria-label="Create account" className="create-account" data-testid="create-account-form">
      <h3>Create account</h3>
      <label htmlFor="new-email">Email</label>
      <input id="new-email" type="email" required value={values.email} onChange={set('email')}
             data-testid="new-email" />
      <label htmlFor="new-name">Name</label>
      <input id="new-name" type="text" required value={values.name} onChange={set('name')} data-testid="new-name" />
      <label htmlFor="new-role">Role</label>
      <select id="new-role" required value={values.role} onChange={set('role')} data-testid="new-role">
        {ROLES.map((role) => <option key={role.value} value={role.value}>{role.label}</option>)}
      </select>
      {needsStore && (
        <>
          <label htmlFor="new-store">Store</label>
          <select id="new-store" required value={values.storeId} onChange={set('storeId')} data-testid="new-store">
            <option value="">Choose a store</option>
            {stores.map((store) => <option key={store.id} value={store.id}>{store.name}</option>)}
          </select>
        </>
      )}
      <label htmlFor="new-password">Initial password</label>
      <input id="new-password" type="password" autoComplete="new-password" required minLength={8}
             value={values.password} onChange={set('password')} data-testid="new-password" />
      {(error || storesError) && (
        <p role="alert" className="error" data-testid="create-account-error">{error ?? storesError}</p>
      )}
      <button type="submit" disabled={busy} data-testid="create-account-submit">Create account</button>
    </form>
  )
}
