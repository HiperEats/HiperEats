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
}
