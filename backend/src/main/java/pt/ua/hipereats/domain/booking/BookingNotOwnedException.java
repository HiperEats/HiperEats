package pt.ua.hipereats.domain.booking;

/** The booking belongs to another courier, so this courier may not act on it (HE-38). The API answers 403. */
public class BookingNotOwnedException extends RuntimeException {

    public BookingNotOwnedException(long bookingId) {
        super("Booking " + bookingId + " belongs to another courier");
    }
}
