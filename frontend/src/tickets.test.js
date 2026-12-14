import { describe, expect, it } from 'vitest'
import { reasonText } from './tickets'

describe('reasonText', () => {
  it('BR8: shows what the courier wrote for a problem they reported during a use (HE-201)', () => {
    expect(reasonText({ reason: 'COURIER_REPORT', description: 'The brakes are loose' })).toBe(
      'Reported by the courier: The brakes are loose',
    )
  })

  it('shows what the operator wrote for a problem they reported', () => {
    expect(reasonText({ reason: 'OPERATOR_REPORT', description: 'Brake lever is loose' })).toBe('Brake lever is loose')
  })

  it('shows the fault code of a fault', () => {
    expect(reasonText({ reason: 'FAULT', faultCode: 'BRAKE' })).toBe('Fault: BRAKE')
  })
})
