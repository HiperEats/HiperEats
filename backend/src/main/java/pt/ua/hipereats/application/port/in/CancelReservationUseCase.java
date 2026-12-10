package pt.ua.hipereats.application.port.in;

/** Inbound port: a courier cancels their own reservation (HE-38, BR5). */
public interface CancelReservationUseCase {

    /**
     * Cancels the reservation, and its scooter is available again at once.
     *
     * @throws pt.ua.hipereats.domain.booking.BookingNotFoundException if there is no such booking
     * @throws pt.ua.hipereats.domain.booking.BookingNotOwnedException if it is another courier's
     * @throws pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException if it expired or became a use
     */
    void cancel(String courierEmail, long bookingId);
}
