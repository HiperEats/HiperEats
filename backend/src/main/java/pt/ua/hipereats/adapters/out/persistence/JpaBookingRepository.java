package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.UseInProgressRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** The couriers' bookings in PostgreSQL (HE-32). */
@Component
class JpaBookingRepository implements BookingRepository, UseInProgressRepository {

    /** Partial unique index of the migration: one active booking per courier (BR4). */
    static final String ONE_ACTIVE_PER_COURIER = "bookings_one_active_per_courier";

    private static final List<BookingStatus> ACTIVE = Arrays.stream(BookingStatus.values())
            .filter(BookingStatus::isActive)
            .toList();

    private final BookingJpaRepository bookings;
    private final EntityManager entityManager;

    JpaBookingRepository(BookingJpaRepository bookings, EntityManager entityManager) {
        this.bookings = bookings;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Booking> findActiveByCourier(long courierId) {
        return bookings.findFirstByCourierIdAndStatusIn(courierId, ACTIVE).map(BookingEntity::toDomain);
    }

    @Override
    public List<Booking> findReservations() {
        return bookings.findByStatus(BookingStatus.RESERVED).stream()
                .map(BookingEntity::toDomain)
                .toList();
    }

    @Override
    public Optional<Booking> findUseInProgress(String scooterCode) {
        return bookings.findByScooterCodeAndStatus(scooterCode, BookingStatus.IN_USE)
                .map(BookingEntity::toDomain);
    }

    @Override
    public Optional<Booking> findById(long id) {
        return bookings.findById(id).map(BookingEntity::toDomain);
    }

    /** Hibernate keeps the entities a transaction has read: without the refresh, this would be the old one. */
    @Override
    public Optional<Booking> findByIdAgain(long id) {
        Optional<BookingEntity> booking = bookings.findById(id);
        booking.ifPresent(entityManager::refresh);
        return booking.map(BookingEntity::toDomain);
    }

    @Override
    public Optional<String> findScooterCode(long id) {
        return bookings.findScooterCodeById(id);
    }

    @Override
    public Booking save(Booking booking) {
        try {
            return bookings.saveAndFlush(BookingEntity.from(booking)).toDomain();
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && ONE_ACTIVE_PER_COURIER.equalsIgnoreCase(violation.getConstraintName())) {
                throw new BookingRefusedException("BR4", "The courier already has an active booking");
            }
            throw e;
        }
    }
}
