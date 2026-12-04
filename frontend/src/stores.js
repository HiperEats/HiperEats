import { useCallback, useEffect, useState } from 'react'
import { apiFetch } from './api/client'

// The stores of the platform (GET /api/v1/stores, HE-267), for the forms where a store is chosen:
// creating an account (HE-267) and registering a scooter (HE-179).

export const STORES_FAILED = 'The stores could not be loaded.'

/**
 * Loads the stores. `stores` is null until the list arrives; `error` is the message to show when
 * it could not be loaded; `reload` asks for the list again. A 401 leaves both null: apiFetch has
 * already sent the user to the log-in page.
 */
export function useStores() {
  const [stores, setStores] = useState(null)
  const [error, setError] = useState(null)
  const [attempt, setAttempt] = useState(0)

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
          setError(STORES_FAILED)
        }
      }
    }
    void loadStores()
    return () => {
      current = false
    }
  }, [attempt])

  const reload = useCallback(() => {
    setError(null)
    setAttempt((previous) => previous + 1)
  }, [])

  return { stores, error, reload }
}
