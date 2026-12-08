import { stateLabel, typeLabel } from '../scooters'

/** A scooter as the API gives it: its code, type, store (by name, when known) and state. */
export default function ScooterDetails({ scooter, storeName, testId }) {
  return (
    <dl className="scooter-details" data-testid={testId}>
      <dt>Code</dt>
      <dd data-testid="scooter-code">{scooter.code}</dd>
      <dt>Type</dt>
      <dd data-testid="scooter-type">{typeLabel(scooter.type)}</dd>
      <dt>Store</dt>
      <dd data-testid="scooter-store">{storeName ?? scooter.storeId}</dd>
      <dt>State</dt>
      <dd data-testid="scooter-state" data-state={scooter.state}>
        {stateLabel(scooter.state)}
      </dd>
    </dl>
  )
}
