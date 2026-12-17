package pt.ua.hipereats.adapters.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.hipereats.domain.booking.BookingStatus;

interface BookingJpaRepository extends JpaRepository<BookingEntity, Long> {

    /** Only the scooter code: the booking is not loaded, so a later read in the transaction sees it fresh. */
    @Query("select b.scooterCode from BookingEntity b where b.id = :id")
    Optional<String> findScooterCodeById(@Param("id") long id);

    Optional<BookingEntity> findFirstByCourierIdAndStatusIn(long courierId, Collection<BookingStatus> statuses);

    List<BookingEntity> findByStatus(BookingStatus status);

    Optional<BookingEntity> findFirstByScooterCodeAndStatus(String scooterCode, BookingStatus status);

    /**
     * The courier's bookings in the given statuses, with the store of their scooter and the distance each
     * covered, read in one query (HE-39). The store is the scooter's, and a use ends at that store (BR6).
     */
    @Query("select new pt.ua.hipereats.adapters.out.persistence.UseRow(b, s.name, d.distanceKm)"
            + " from BookingEntity b"
            + " join ScooterEntity c on c.code = b.scooterCode"
            + " join StoreEntity s on s.id = c.storeId"
            + " left join UseDistanceEntity d on d.bookingId = b.id"
            + " where b.courierId = :courierId and b.status in :statuses")
    List<UseRow> findUsesOfCourier(
            @Param("courierId") long courierId, @Param("statuses") Collection<BookingStatus> statuses);
}
