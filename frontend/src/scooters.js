// The scooter types and states as the API names them (ScooterType and ScooterState in the backend),
// with the words the web UI shows for them.

export const SCOOTER_TYPES = [
  { value: 'STANDARD', label: 'Standard' },
  { value: 'LONG_RANGE', label: 'Long range' },
]

const STATE_LABELS = {
  INACTIVE: 'Inactive',
  AVAILABLE: 'Available',
  RESERVED: 'Reserved',
  IN_USE: 'In use',
  MAINTENANCE: 'Maintenance',
  RETIRED: 'Retired',
}

/** The word shown for a type; an unknown one is shown as the API sent it. */
export function typeLabel(type) {
  return SCOOTER_TYPES.find((option) => option.value === type)?.label ?? type
}

/** The word shown for a state; an unknown one is shown as the API sent it. */
export function stateLabel(state) {
  return Object.hasOwn(STATE_LABELS, state) ? STATE_LABELS[state] : state
}
