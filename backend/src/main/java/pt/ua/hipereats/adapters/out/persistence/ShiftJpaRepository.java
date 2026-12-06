package pt.ua.hipereats.adapters.out.persistence;

import java.time.Instant;
import java.util.List;
import org.springframework.data.repository.Repository;

/** Read-only on purpose: shifts are loaded as data, never saved through the application (HE-214). */
interface ShiftJpaRepository extends Repository<ShiftEntity, Long> {

    List<ShiftEntity> findByCourierIdAndStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAt(
            long courierId, Instant from, Instant to);
}
