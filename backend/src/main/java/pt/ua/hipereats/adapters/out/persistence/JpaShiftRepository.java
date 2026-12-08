package pt.ua.hipereats.adapters.out.persistence;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.domain.shift.Shift;

/** The couriers' shifts in PostgreSQL (HE-214). */
@Component
class JpaShiftRepository implements ShiftRepository {

    private final ShiftJpaRepository shifts;

    JpaShiftRepository(ShiftJpaRepository shifts) {
        this.shifts = shifts;
    }

    @Override
    public List<Shift> findStartingBetween(long courierId, Instant from, Instant to) {
        return shifts
                .findByCourierIdAndStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAt(courierId, from, to)
                .stream()
                .map(ShiftEntity::toDomain)
                .toList();
    }
}
