/** Times of the platform, Europe/Lisbon, whatever the zone of the browser. */
const LISBON_DATE_TIME = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Lisbon',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** "11 Dec 2026, 12:19" */
export function lisbonDateTime(isoDateTime) {
  return LISBON_DATE_TIME.format(new Date(isoDateTime))
}
