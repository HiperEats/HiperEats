package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * A row of {@code use_distances}: the kilometres a use has covered (HE-198, BR10). Written by
 * {@link JpaUseDistanceRepository}; mapped here so that the query of the courier's uses can join it (HE-39).
 */
@Entity
@Table(name = "use_distances")
class UseDistanceEntity {

    @Id
    @Column(name = "booking_id")
    private long bookingId;

    @Column(name = "distance_km", nullable = false, precision = 8, scale = 3)
    private BigDecimal distanceKm;

    protected UseDistanceEntity() {
        // for JPA
    }
}
