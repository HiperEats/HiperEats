package pt.ua.hipereats.application.port.in;

import java.util.Optional;
import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier reads one of their own bookings (HE-32). */
public interface CourierBookingQuery {

    /** The booking, if it exists and is this courier's; another courier's is not found. */
    Optional<Booking> findForCourier(String courierEmail, long bookingId);
}
