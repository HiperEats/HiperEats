package pt.ua.hipereats.application;

import java.time.Instant;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Expires a reservation that is past its validity (HE-33, BR5). Used by the expiry job, and by a courier's
 * new reservation, which finds its own expired one. It runs in the transaction of its caller: the scooter is
 * locked and the booking read again, so a reservation that was used or expired meanwhile is left alone.
 */
final class ReservationExpiry {

    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final ReservationRule reservationRule;

    ReservationExpiry(ScooterRepository scooters, BookingRepository bookings, ReservationRule reservationRule) {
        this.scooters = scooters;
        this.bookings = bookings;
        this.reservationRule = reservationRule;
    }

    /**
     * Expires the reservation if it is no longer valid at {@code now}; its scooter is available again.
     *
     * @param listed the reservation as it was read before its scooter was locked
     * @return true if this call expired it
     * @throws IllegalStateException if its scooter or the booking is no longer stored
     */
    boolean expireIfInvalid(Booking listed, Instant now) {
        Scooter scooter = scooters.findAndLock(listed.scooterCode())
                .orElseThrow(() -> new IllegalStateException("Reserved scooter not found: " + listed.scooterCode()));
        Booking current = bookings.findByIdAgain(listed.id())
                .orElseThrow(() -> new IllegalStateException("Reservation not found: " + listed.id()));
        if (current.status() != BookingStatus.RESERVED || reservationRule.isValidAt(current.reservedAt(), now)) {
            return false;
        }
        scooters.update(scooter.release(), ScooterState.RESERVED);
        bookings.save(current.expire());
        return true;
    }
}
