import { useEffect, useState } from 'react'

const MESSAGES = {
  checking: 'Checking the backend…',
  up: 'Backend is up',
  down: 'Backend is unreachable',
}

// Walking skeleton (HE-16): shows whether the web UI can reach the backend.
export default function BackendStatus() {
  const [status, setStatus] = useState('checking')

  useEffect(() => {
    fetch('/api/status')
      .then((response) => (response.ok ? response.json() : Promise.reject(new Error(`HTTP ${response.status}`))))
      .then((body) => setStatus(body.status === 'UP' ? 'up' : 'down'))
      .catch(() => setStatus('down'))
  }, [])

  return (
    <p role="status" data-testid="backend-status" className={`status status-${status}`}>
      {MESSAGES[status]}
    </p>
  )
}
