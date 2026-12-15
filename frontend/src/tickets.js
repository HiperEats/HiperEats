// How the web UI shows a maintenance ticket (HE-62, HE-200).

const DUE_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** "10 Dec, 21:00": when a ticket is due, in Europe/Lisbon, whatever the zone of the browser. */
export function dueTime(dueAt) {
  return DUE_TIME.format(new Date(dueAt))
}

/** Why a ticket was opened; an unknown reason is shown as the API sent it. */
export function reasonText({ reason, faultCode, description }) {
  switch (reason) {
    case 'LOW_BATTERY':
      return 'Low battery'
    case 'FAULT':
      return `Fault: ${faultCode}`
    case 'OPERATOR_REPORT':
      return description
    case 'COURIER_REPORT':
      return `Reported by the courier: ${description}`
    default:
      return reason
  }
}
