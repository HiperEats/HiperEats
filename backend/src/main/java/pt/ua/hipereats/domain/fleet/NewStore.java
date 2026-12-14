package pt.ua.hipereats.domain.fleet;

/**
 * A store the operator registers (HE-859), before it is stored. The name and the address are kept
 * without the spaces around them.
 *
 * @param name          1 to {@link #MAX_NAME_LENGTH} characters, not blank; unique among the stores,
 *                      whatever the case (checked when the store is stored)
 * @param address       1 to {@link #MAX_ADDRESS_LENGTH} characters, not blank
 * @param position      the centre of the store's parking area (BR12), from which the delivery radius
 *                      is measured (BR2)
 * @param fleetCapacity the most scooters the store may hold (BR13), at least 1
 */
public record NewStore(String name, String address, GeoPosition position, int fleetCapacity) {

    /** The longest name of a store, in characters (an assumption of the team). */
    public static final int MAX_NAME_LENGTH = 100;

    /** The longest address of a store, in characters (an assumption of the team). */
    public static final int MAX_ADDRESS_LENGTH = 200;

    public NewStore {
        throw new UnsupportedOperationException("HE-859: not implemented yet");
    }
}
