package pt.ua.hipereats.application;

import java.time.Clock;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.CancelReservationUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.booking.ReservationRule;

/**
 * A courier cancels their own reservation (HE-38, BR5).
 *
 * <p>Red step of HE-38: this stub does nothing yet, so the tests of {@code CancelReservationServiceTest}
 * fail on their assertions. The implementation comes in the next commit.
 */
public class CancelReservationService implements CancelReservationUseCase {

    @SuppressWarnings("java:S107") // one port or rule per dependency, as in ReserveScooterService
    public CancelReservationService(
            UserAccountRepository accounts,
            ScooterRepository scooters,
            BookingRepository bookings,
            ReservationRule reservationRule,
            Clock clock,
            TransactionOperations transaction) {}

    @Override
    public void cancel(String courierEmail, long bookingId) {
        // Not implemented yet (red step of HE-38).
    }
}
