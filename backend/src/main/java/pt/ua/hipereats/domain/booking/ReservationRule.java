package pt.ua.hipereats.domain.booking;

import java.time.Duration;
import java.time.Instant;

/**
 * BR5: a reservation is valid for a while after it is made. The validity comes from configuration
 * (Product Specification, 3.2: 15 min); the chain manager will change it for all stores.
 *
 * @param validity how long a reservation holds the scooter
 */
public record ReservationRule(Duration validity) {

    /** True if a reservation made at {@code reservedAt} is still valid at {@code moment} (its end included). */
    public boolean isValidAt(Instant reservedAt, Instant moment) {
        return !moment.isAfter(reservedAt.plus(validity));
    }
}
