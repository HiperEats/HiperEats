package pt.ua.hipereats.application;

/** Only the courier of a use can end it (HE-34). */
public class BookingOfAnotherCourierException extends RuntimeException {

    public BookingOfAnotherCourierException(long bookingId) {
        super("Use " + bookingId + " is another courier's");
    }
}
