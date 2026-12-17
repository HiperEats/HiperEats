package pt.ua.hipereats.application;

/** The booking exists, but it is not a use in progress: a reservation, or a use already ended (HE-201). */
public class UseNotInProgressException extends RuntimeException {

    public UseNotInProgressException(long bookingId) {
        super("Booking " + bookingId + " is not a use in progress");
    }
}
