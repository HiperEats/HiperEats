package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import pt.ua.hipereats.domain.shift.Shift;

/** A row of {@code shifts} (HE-214). Shifts are only read: they are loaded as data. */
@Entity
@Table(name = "shifts")
class ShiftEntity {

    @Id
    private Long id;

    @Column(name = "courier_id", nullable = false)
    private long courierId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    protected ShiftEntity() {
        // for JPA
    }

    Shift toDomain() {
        return new Shift(id, courierId, startsAt, endsAt);
    }
}
