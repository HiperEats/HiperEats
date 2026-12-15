package pt.ua.hipereats.domain.booking;

import java.time.Duration;
import java.time.Instant;

/**
 * BR5: a reservation is valid for a while after it is made. The validity comes from configuration
 * (Product Specification, 3.2: 15 min); the chain manager changes it for all stores (HE-483, see
 * {@code StoredReservationRule}).
 */
public class ReservationRule {

    private final Duration validity;

    /** @param validity how long a reservation holds the scooter */
    public ReservationRule(Duration validity) {
        this.validity = validity;
    }

    /** How long a reservation made now holds the scooter. */
    public Duration validity() {
        return validity;
    }

    /** When a reservation made at {@code reservedAt} stops holding the scooter. */
    public Instant validUntil(Instant reservedAt) {
        return reservedAt.plus(validity);
    }

    /**
     * True if the reservation is still valid at {@code moment} (its end included). A reservation keeps the end
     * it was given when it was made; one without it (made before it was kept) is judged by its time.
     */
    public boolean isValidAt(Booking reservation, Instant moment) {
        Instant until = reservation.reservedUntil() != null
                ? reservation.reservedUntil()
                : validUntil(reservation.reservedAt());
        return !moment.isAfter(until);
    }

    /** True if a reservation made at {@code reservedAt} is still valid at {@code moment} (its end included). */
    public boolean isValidAt(Instant reservedAt, Instant moment) {
        return !moment.isAfter(reservedAt.plus(validity));
    }
}
