package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * Releases the reservations that were not used within their validity (HE-33, BR5). Run on a schedule:
 * the reservation of a scooter is kept until it expires, then the scooter is available again.
 */
@Service
public class ExpireReservationsService implements ExpireReservationsUseCase {

    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final ReservationRule reservationRule;
    private final Clock clock;

    public ExpireReservationsService(
            ScooterRepository scooters, BookingRepository bookings, ReservationRule reservationRule, Clock clock) {
        this.scooters = scooters;
        this.bookings = bookings;
        this.reservationRule = reservationRule;
        this.clock = clock;
    }

    @Override
    @Transactional
    public int expireReservations() {
        Instant now = clock.instant();
        int expired = 0;
        for (Booking reservation : bookings.findReservations()) {
            if (reservationRule.isValidAt(reservation.reservedAt(), now)) {
                continue;
            }
            Scooter scooter = scooters.findAndLock(reservation.scooterCode())
                    .orElseThrow(() ->
                            new IllegalStateException("Reserved scooter not found: " + reservation.scooterCode()));
            scooters.update(scooter.release(), ScooterState.RESERVED);
            bookings.save(reservation.expire());
            expired++;
        }
        return expired;
    }
}
