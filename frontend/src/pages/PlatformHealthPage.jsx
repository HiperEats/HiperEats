import { TableRegion } from '../components/UI'
import { useEffect, useState } from 'react'
import { apiFetch } from '../api/client'

const LOAD_FAILED = 'The platform health could not be loaded. Try again.'

const COMPONENT_NAMES = {
  backend: 'Backend',
  database: 'Database',
  'mqtt-broker': 'MQTT broker',
  simulator: 'Simulator',
}

const ROLE_NAMES = {
  COURIER: 'Courier',
  TECHNICIAN: 'Technician',
  OPERATOR: 'Operator',
  CHAIN_MANAGER: 'Chain manager',
  ADMIN: 'Admin',
}

/**
 * The health of the platform for the admin (HE-486): each component up or down, and the number of
 * accounts of each role. The backend computes both; the page only shows them.
 */
export default function PlatformHealthPage({ title }) {
  const [health, setHealth] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let current = true
    async function load() {
      try {
        const response = await apiFetch('/api/v1/admin/platform-health')
        if (response.status === 401) {
          return
        }
        if (!response.ok) {
          throw new Error(LOAD_FAILED)
        }
        const body = await response.json()
        if (current) {
          setHealth(body)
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

  return (
    <section>
      <h2>{title}</h2>
      {error && (
        <p role="alert" className="error" data-testid="platform-health-error">
          {error}
        </p>
      )}
      {health === null && !error && <p>Loading the platform health…</p>}
      {health !== null && (
        <>
          <TableRegion label="Components">
            <table data-testid="components-table">
              <caption>Components</caption>
              <thead>
                <tr>
                  <th scope="col">Component</th>
                  <th scope="col">Status</th>
                </tr>
              </thead>
              <tbody>
                {health.components.map((component) => (
                  <tr key={component.name}>
                    <td>{COMPONENT_NAMES[component.name] ?? component.name}</td>
                    <td>{component.up ? 'Up' : 'Down'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableRegion>
          <TableRegion label="Accounts by role">
            <table data-testid="accounts-by-role-table">
              <caption>Accounts by role</caption>
              <thead>
                <tr>
                  <th scope="col">Role</th>
                  <th scope="col">Accounts</th>
                </tr>
              </thead>
              <tbody>
                {Object.keys(ROLE_NAMES).map((role) => (
                  <tr key={role}>
                    <td>{ROLE_NAMES[role]}</td>
                    <td>{health.accountsByRole[role] ?? 0}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableRegion>
        </>
      )}
    </section>
  )
}
