import { describe, expect, it } from 'vitest'
import { stateLabel, typeLabel } from './scooters'

describe('scooter words', () => {
  it.each([
    ['STANDARD', 'Standard'],
    ['LONG_RANGE', 'Long range'],
    ['CARGO', 'CARGO'],
  ])('when the type is %s, shows "%s"', (type, label) => {
    expect(typeLabel(type)).toBe(label)
  })

  it.each([
    ['INACTIVE', 'Inactive'],
    ['AVAILABLE', 'Available'],
    ['IN_USE', 'In use'],
    ['RETIRED', 'Retired'],
    ['PARKED', 'PARKED'],
    ['constructor', 'constructor'],
  ])('when the state is %s, shows "%s"', (state, label) => {
    expect(stateLabel(state)).toBe(label)
  })
})
