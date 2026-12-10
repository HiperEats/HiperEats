package pt.ua.hipereats.adapters.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.hipereats.domain.booking.BookingStatus;

interface BookingJpaRepository extends JpaRepository<BookingEntity, Long> {

    Optional<BookingEntity> findFirstByCourierIdAndStatusIn(long courierId, Collection<BookingStatus> statuses);

    List<BookingEntity> findByStatus(BookingStatus status);
}
