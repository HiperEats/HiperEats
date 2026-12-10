package pt.ua.hipereats.domain.booking;

/**
 * The reservation can no longer be cancelled: it expired (BR5), or it already became a use (HE-38). The
 * API answers 409 Conflict.
 */
public class ReservationNoLongerActiveException extends RuntimeException {

    public ReservationNoLongerActiveException(long bookingId) {
        super("Reservation " + bookingId + " is no longer active");
    }
}
