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
        name = required("name", name, MAX_NAME_LENGTH);
        address = required("address", address, MAX_ADDRESS_LENGTH);
        if (position == null) {
            throw new IllegalArgumentException("The location of the store is required");
        }
        if (fleetCapacity < 1) {
            throw new IllegalArgumentException("The fleet capacity is at least 1 (BR13): " + fleetCapacity);
        }
    }

    /**
     * The text without the spaces around it, 1 to {@code max} characters, with no control characters: the
     * database refuses NUL in text, and a line break has no place in a name or an address.
     */
    private static String required(String field, String text, int max) {
        String stripped = text == null ? "" : text.strip();
        if (stripped.isEmpty() || stripped.length() > max) {
            throw new IllegalArgumentException("The " + field + " of the store has 1 to " + max + " characters");
        }
        if (stripped.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("The " + field + " of the store has no control characters");
        }
        return stripped;
    }
}
