import { useState } from 'react'
import { flushSync } from 'react-dom'

// The limit of the API for the reason of a ticket, without the spaces around it.
const MAX_REASON = 500

/** The message of an invalid reason; null when it can be sent. */
function validate(reason) {
  if (!reason) {
    return 'Enter the reason.'
  }
  return reason.length > MAX_REASON ? `Use at most ${MAX_REASON} characters.` : null
}

/**
 * Asks the operator why a scooter goes to maintenance (HE-200). The page sends the reason
 * (`onSend`); while it does (`busy`), the form cannot be closed.
 */
export default function MaintenanceForm({ busy, onSend, onCancel }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState(null)

  function submit(event) {
    event.preventDefault()
    const field = event.currentTarget.elements.namedItem('reason')
    const trimmed = reason.trim()
    const invalid = validate(trimmed)
    // Rendered at once, so that the field has its error when it gets the focus.
    flushSync(() => setError(invalid))
    if (invalid) {
      field.focus()
    } else {
      onSend(trimmed)
    }
  }

  function keyDown(event) {
    if (event.key === 'Escape' && !busy) {
      onCancel()
    }
  }

  return (
    <form
      className="stacked-form"
      aria-label="Send to maintenance"
      onSubmit={submit}
      onKeyDown={keyDown}
      noValidate
      data-testid="maintenance-form"
    >
      <label htmlFor="maintenance-reason">Reason</label>
      <textarea
        id="maintenance-reason"
        name="reason"
        required
        autoFocus
        rows={4}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
        data-testid="maintenance-reason"
        {...(error ? { 'aria-invalid': true, 'aria-describedby': 'maintenance-reason-error' } : {})}
      />
      {error && (
        <p id="maintenance-reason-error" className="error" data-testid="maintenance-reason-error">
          {error}
        </p>
      )}
      <div className="actions">
        <button type="submit" disabled={busy} data-testid="maintenance-submit">
          Send
        </button>
        <button type="button" disabled={busy} onClick={onCancel} className="secondary" data-testid="maintenance-cancel">
          Cancel
        </button>
      </div>
    </form>
  )
}
