package pt.ua.hipereats.application;

/** The booking, a use (HE-34) or a reservation (HE-38), belongs to another courier, so it may not be acted on. */
public class BookingOfAnotherCourierException extends RuntimeException {

    public BookingOfAnotherCourierException(long bookingId) {
        super("Booking " + bookingId + " belongs to another courier");
    }
}
