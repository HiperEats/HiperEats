package pt.ua.hipereats.domain.booking;

/** Where a booking of a scooter is. Cancelling a reservation (HE-38) add theirs. */
public enum BookingStatus {
    /** The scooter waits for the courier (HE-33). */
    RESERVED,
    /** The courier is using the scooter (HE-32). */
    IN_USE,
    /** The reservation was not used within its validity; the scooter is available again (HE-33, BR5). */
    EXPIRED,
    /** The use ended with the scooter locked at its store (HE-34). */
    ENDED;

    /** Whether the booking holds its scooter and counts for BR4 (one active booking per courier). */
    public boolean isActive() {
        return this == RESERVED || this == IN_USE;
    }
}
