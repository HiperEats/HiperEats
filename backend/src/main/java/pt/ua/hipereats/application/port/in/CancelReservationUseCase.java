package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.booking.Booking;

/** Inbound port: a courier cancels their own reservation (HE-38, BR5). */
public interface CancelReservationUseCase {

    /**
     * Cancels the reservation, and its scooter is available again at once.
     *
     * @return the cancelled reservation
     * @throws pt.ua.hipereats.domain.booking.BookingNotFoundException if there is no such booking
     * @throws pt.ua.hipereats.application.BookingOfAnotherCourierException if it is another courier's
     * @throws pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException if it expired or became a use
     */
    Booking cancel(String courierEmail, long bookingId);
}
