package pt.ua.hipereats.domain.fleet;

import java.util.EnumSet;
import java.util.Set;

/**
 * A scooter of the fleet.
 *
 * <p>Each change of state names the states it may start from (Product Specification, 3.3); any
 * other change is refused.
 *
 * @param code    identifies the scooter on the platform and in its telemetry ({@code scooterCode})
 * @param storeId the store whose fixed fleet the scooter belongs to
 */
public record Scooter(String code, ScooterType type, ScooterState state, long storeId) {

    /** The operator activates the scooter: only an inactive scooter becomes available (HE-30). */
    public Scooter activate() {
        return changeState(ScooterState.AVAILABLE, EnumSet.of(ScooterState.INACTIVE));
    }

    /**
     * The operator deactivates the scooter: only an available scooter or one in maintenance becomes
     * inactive, so a scooter in use, or reserved for a courier, is refused (HE-30).
     */
    public Scooter deactivate() {
        return changeState(ScooterState.INACTIVE, EnumSet.of(ScooterState.AVAILABLE, ScooterState.MAINTENANCE));
    }

    /**
     * The operator retires the scooter: only an inactive scooter is retired, and a retired scooter
     * never changes state again, since no change starts from {@code RETIRED} (HE-37).
     */
    public Scooter retire() {
        return changeState(ScooterState.RETIRED, EnumSet.of(ScooterState.INACTIVE));
    }

    /**
     * A courier starts a use right away: only an available scooter goes into use, and the platform
     * then unlocks it (HE-32, BR12).
     */
    public Scooter startUse() {
        return changeState(ScooterState.IN_USE, EnumSet.of(ScooterState.AVAILABLE));
    }

    /**
     * A courier reserves the scooter for a delivery: only an available scooter is reserved, so the
     * other couriers no longer see it (HE-33).
     */
    public Scooter reserve() {
        return changeState(ScooterState.RESERVED, EnumSet.of(ScooterState.AVAILABLE));
    }

    /**
     * The courier who holds the reservation starts its use: the reserved scooter goes into use (HE-32,
     * BR5). Whether the reservation is this courier's and still valid is checked by the use case.
     */
    public Scooter startReservedUse() {
        return changeState(ScooterState.IN_USE, EnumSet.of(ScooterState.RESERVED));
    }

    /** The use ends with the scooter locked at its store: it is available again (HE-34, BR12). */
    public Scooter endUse() {
        return changeState(ScooterState.AVAILABLE, EnumSet.of(ScooterState.IN_USE));
    }

    /** The use ends with low battery or after a fault: the scooter goes to maintenance (HE-34, BR8). */
    public Scooter endUseInMaintenance() {
        return changeState(ScooterState.MAINTENANCE, EnumSet.of(ScooterState.IN_USE));
    }

    /**
     * The operator or a technician noticed a problem (HE-200), or the scooter reported a fault in its
     * telemetry (HE-197): only an available scooter goes to maintenance, so that it is not booked (BR8).
     */
    public Scooter sendToMaintenance() {
        return changeState(ScooterState.MAINTENANCE, EnumSet.of(ScooterState.AVAILABLE));
    }

    /** The ticket that sent it to maintenance is closed: the scooter is fixed and available again (HE-203, BR11). */
    public Scooter returnFromMaintenance() {
        return changeState(ScooterState.AVAILABLE, EnumSet.of(ScooterState.MAINTENANCE));
    }

    /** A reservation expires, or is cancelled: the reserved scooter is available again (HE-33, BR5). */
    public Scooter release() {
        return changeState(ScooterState.AVAILABLE, EnumSet.of(ScooterState.RESERVED));
    }

    private Scooter changeState(ScooterState target, Set<ScooterState> allowedFrom) {
        if (!allowedFrom.contains(state)) {
            throw new ScooterStateChangeRefusedException(code, state, target);
        }
        return new Scooter(code, type, target, storeId);
    }
}
