package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.CancelReservationUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingNotFoundException;
import pt.ua.hipereats.domain.booking.BookingNotOwnedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * A courier cancels their own reservation (HE-38, BR5). The reservation is cancelled only while it is
 * still valid and has not become a use; then its scooter is available again at once.
 *
 * <p>Only the scooter code is read before the scooter row is locked. The booking is loaded under the lock,
 * so a cancel that waited for a concurrent cancel or use sees its result: of the two, one wins.
 */
@Service
public class CancelReservationService implements CancelReservationUseCase {

    private final UserAccountRepository accounts;
    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final ReservationRule reservationRule;
    private final Clock clock;
    private final TransactionOperations transaction;

    public CancelReservationService(
            UserAccountRepository accounts,
            ScooterRepository scooters,
            BookingRepository bookings,
            ReservationRule reservationRule,
            Clock clock,
            TransactionOperations transaction) {
        this.accounts = accounts;
        this.scooters = scooters;
        this.bookings = bookings;
        this.reservationRule = reservationRule;
        this.clock = clock;
        this.transaction = transaction;
    }

    @Override
    public Booking cancel(String courierEmail, long bookingId) {
        return transaction.execute(status -> cancelInTransaction(courierEmail, bookingId));
    }

    private Booking cancelInTransaction(String courierEmail, long bookingId) {
        Instant now = clock.instant();
        UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .orElseThrow(() -> new BookingNotOwnedException(bookingId));
        // Only the scooter code before the lock: the booking itself is loaded under the lock, so that
        // of two requests that cancel the same reservation at once, the second sees it cancelled.
        String scooterCode =
                bookings.findScooterCode(bookingId).orElseThrow(() -> new BookingNotFoundException(bookingId));
        Scooter scooter = scooters.findAndLock(scooterCode)
                .orElseThrow(() -> new IllegalStateException("Reserved scooter not found: " + scooterCode));
        Booking current = bookings.findById(bookingId).orElseThrow(() -> new BookingNotFoundException(bookingId));
        if (current.courierId() != courier.id()) {
            throw new BookingNotOwnedException(bookingId);
        }
        if (current.status() != BookingStatus.RESERVED || !reservationRule.isValidAt(current.reservedAt(), now)) {
            throw new ReservationNoLongerActiveException(bookingId);
        }
        scooters.update(scooter.release(), ScooterState.RESERVED);
        return bookings.save(current.cancel());
    }
}
