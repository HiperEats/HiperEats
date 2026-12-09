package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Releases the reservations that were not used within their validity (HE-33, BR5). Run on a schedule:
 * the reservation of a scooter is kept until it expires, then the scooter is available again.
 *
 * <p>Each reservation is expired in its own transaction, after its scooter is locked and the booking is
 * read again: a reservation that was used meanwhile is left alone, and one that fails is logged without
 * stopping the others.
 */
@Service
public class ExpireReservationsService implements ExpireReservationsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ExpireReservationsService.class);

    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final ReservationRule reservationRule;
    private final Clock clock;
    private final TransactionOperations transaction;

    public ExpireReservationsService(
            ScooterRepository scooters,
            BookingRepository bookings,
            ReservationRule reservationRule,
            Clock clock,
            TransactionOperations transaction) {
        this.scooters = scooters;
        this.bookings = bookings;
        this.reservationRule = reservationRule;
        this.clock = clock;
        this.transaction = transaction;
    }

    @Override
    public int expireReservations() {
        int expired = 0;
        for (Booking reservation : bookings.findReservations()) {
            if (isExpiredReservation(reservation)) {
                try {
                    Boolean done = transaction.execute(status -> expireInTransaction(reservation));
                    if (Boolean.TRUE.equals(done)) {
                        expired++;
                    }
                } catch (RuntimeException e) {
                    log.error("Reservation {} of {} not expired", reservation.id(), reservation.scooterCode(), e);
                }
            }
        }
        return expired;
    }

    private boolean isExpiredReservation(Booking reservation) {
        return !reservationRule.isValidAt(reservation.reservedAt(), clock.instant());
    }

    private boolean expireInTransaction(Booking listed) {
        Scooter scooter = scooters.findAndLock(listed.scooterCode())
                .orElseThrow(() -> new IllegalStateException("Reserved scooter not found: " + listed.scooterCode()));
        Booking current = bookings.findById(listed.id())
                .orElseThrow(() -> new IllegalStateException("Reservation not found: " + listed.id()));
        Instant now = clock.instant();
        if (current.status() != BookingStatus.RESERVED || reservationRule.isValidAt(current.reservedAt(), now)) {
            return false;
        }
        scooters.update(scooter.release(), ScooterState.RESERVED);
        bookings.save(current.expire());
        return true;
    }
}
