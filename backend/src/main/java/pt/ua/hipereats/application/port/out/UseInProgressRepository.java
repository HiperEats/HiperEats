package pt.ua.hipereats.application.port.out;

import java.util.Optional;
import pt.ua.hipereats.domain.booking.Booking;

/** Outbound port: the use in progress of a scooter (HE-197). */
@FunctionalInterface
public interface UseInProgressRepository {

    /** The booking of the scooter that is in use; there is at most one, as a scooter in use cannot be booked. */
    Optional<Booking> findUseInProgress(String scooterCode);
}
