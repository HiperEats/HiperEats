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
     * The booking as it is stored now, not as it was read earlier in this transaction (HE-33). Used under
     * the scooter's lock, to see the changes of a concurrent request. Called inside a transaction.
     */
    Optional<Booking> findByIdAgain(long id);

    /** The bookings that are reservations (not yet a use nor expired). */
    List<Booking> findReservations();

    /** The use in progress of the scooter, if any (HE-198, BR10): the booking whose status is IN_USE. */
    Optional<Booking> findInUseByScooter(String scooterCode);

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
