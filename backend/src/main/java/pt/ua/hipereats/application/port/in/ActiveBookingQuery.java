package pt.ua.hipereats.application.port.in;

import java.util.Optional;
import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: the courier's active booking, a reservation or a use (HE-34: the use to end). */
public interface ActiveBookingQuery {

    Optional<Booking> findActive(String courierEmail);
}
