import { useEffect, useState } from 'react'
import { apiFetch, problemMessage, sendJson } from '../api/client'
import CreateAccountForm from './CreateAccountForm'

const LOAD_FAILED = 'The accounts could not be loaded. Try again.'
const CHANGE_FAILED = 'The account could not be changed. Try again.'

const ROLE_NAMES = {
  COURIER: 'Courier',
  TECHNICIAN: 'Technician',
  OPERATOR: 'Operator',
  CHAIN_MANAGER: 'Chain manager',
  ADMIN: 'Admin',
}

/**
 * The accounts of the platform, for the admin (HE-182, API of HE-36), with the form to create one
 * (HE-267): each account with its email, role
 * and status, and a button to deactivate or activate it after a confirmation. The rules (not your
 * own account, not the last active admin) are checked by the backend; the page shows its refusal.
 */
export default function AccountsPage({ title }) {
  const [accounts, setAccounts] = useState(null)
  const [error, setError] = useState(null)
  /** The id of the account whose change waits for a confirmation. */
  const [confirming, setConfirming] = useState(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/users')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const list = await response.json()
        if (current) {
          setAccounts(list)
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

  async function change(account) {
    setBusy(true)
    setError(null)
    try {
      const response = await sendJson(`/api/v1/users/${account.id}`, 'PATCH', { active: !account.active })
      if (response.ok) {
        const changed = await response.json()
        setAccounts((list) => list.map((item) => (item.id === changed.id ? changed : item)))
      } else if (response.status !== 401) {
        setError(await problemMessage(response, CHANGE_FAILED))
      }
    } catch {
      setError(CHANGE_FAILED)
    } finally {
      setConfirming(null)
      setBusy(false)
    }
  }

  return (
    <section>
      <h2>{title}</h2>
      <CreateAccountForm onCreated={(account) => setAccounts((list) => [...(list ?? []), account])} />
      {error && (
        <p role="alert" className="error" data-testid="accounts-error">
          {error}
        </p>
      )}
      {accounts === null && !error && <p>Loading the accounts…</p>}
      {accounts !== null && (
        <table data-testid="accounts-table">
          <thead>
            <tr>
              <th scope="col">Email</th>
              <th scope="col">Role</th>
              <th scope="col">Status</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {accounts.map((account) => {
              const action = account.active ? 'Deactivate' : 'Activate'
              return (
                <tr key={account.id} data-testid={`account-${account.id}`}>
                  <td>{account.email}</td>
                  <td>{ROLE_NAMES[account.role] ?? account.role}</td>
                  <td>{account.active ? 'Active' : 'Inactive'}</td>
                  <td>
                    {confirming === account.id ? (
                      <span className="confirm">
                        {`${action} ${account.email}?`}
                        <button
                          type="button"
                          onClick={() => change(account)}
                          disabled={busy}
                          data-testid={`confirm-${account.id}`}
                        >
                          Confirm
                        </button>
                        <button type="button" onClick={() => setConfirming(null)} disabled={busy}>
                          Cancel
                        </button>
                      </span>
                    ) : (
                      <button
                        type="button"
                        onClick={() => setConfirming(account.id)}
                        disabled={busy}
                        data-testid={`toggle-${account.id}`}
                      >
                        {action}
                      </button>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
    </section>
  )
}
