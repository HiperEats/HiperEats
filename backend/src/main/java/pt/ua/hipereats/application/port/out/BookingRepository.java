package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.domain.booking.Booking;

/** Outbound port: the couriers' bookings of scooters (HE-32, HE-33). */
public interface BookingRepository {

    /** The courier's active booking (a reservation or a use); there is at most one (BR4). */
    Optional<Booking> findActiveByCourier(long courierId);

    Optional<Booking> findById(long id);

    /**
     * The booking as it is stored now, even if this transaction has already read it (HE-33). A use case
     * that loaded the booking before it locked the scooter reads it again with this, under the lock, to
     * see the changes of a concurrent request: {@link #findById} may return it as it was first read.
     * Called inside a transaction.
     */
    default Optional<Booking> findByIdAgain(long id) {
        return findById(id);
    }

    /** The bookings that are reservations (not yet a use nor expired). */
    List<Booking> findReservations();

    /**
     * The code of the scooter of a booking, read without loading the booking (HE-34): a use case reads
     * it before it locks the scooter, then loads the booking under the lock, so that it sees the
     * changes of a concurrent request.
     */
    default Optional<String> findScooterCode(long id) {
        return findById(id).map(Booking::scooterCode);
    }

    /**
     * Stores a new booking (no id) or the changes of a stored one, and returns it with its id.
     *
     * @throws pt.ua.hipereats.domain.booking.BookingRefusedException (BR4) if the courier already has
     *         another active booking, stored meanwhile by a concurrent request
     */
    Booking save(Booking booking);
}
