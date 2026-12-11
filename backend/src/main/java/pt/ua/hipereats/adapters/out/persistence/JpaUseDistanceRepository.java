package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;

/** The distance each use has covered, in PostgreSQL (HE-198, BR10). */
@Component
class JpaUseDistanceRepository implements UseDistanceRepository {

    private final EntityManager entityManager;

    JpaUseDistanceRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public BigDecimal distanceOf(long bookingId) {
        List<?> rows = entityManager
                .createNativeQuery("select distance_km from use_distances where booking_id = :id")
                .setParameter("id", bookingId)
                .getResultList();
        return rows.isEmpty() ? BigDecimal.ZERO : (BigDecimal) rows.getFirst();
    }

    /** One statement, so that two readings added at once never lose one of the distances. */
    @Override
    @Transactional
    public void add(long bookingId, BigDecimal kilometres) {
        entityManager
                .createNativeQuery("insert into use_distances (booking_id, distance_km) values (:id, :km) "
                        + "on conflict (booking_id) do update "
                        + "set distance_km = use_distances.distance_km + excluded.distance_km")
                .setParameter("id", bookingId)
                .setParameter("km", kilometres)
                .executeUpdate();
    }
}
