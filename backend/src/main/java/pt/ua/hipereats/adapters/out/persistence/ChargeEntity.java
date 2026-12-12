package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

/**
 * A row of {@code charges} (HE-204, BR7; the damage charges of HE-203, BR11). The currency is always EUR, a
 * column default.
 */
@Entity
@Table(name = "charges")
class ChargeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "maintenance_ticket_id")
    private Long maintenanceTicketId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChargeType type;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChargeStatus status;

    @Column(name = "stripe_reference")
    private String stripeReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ChargeEntity() {
        // for JPA
    }

    static ChargeEntity from(Charge charge) {
        ChargeEntity entity = new ChargeEntity();
        entity.id = charge.id();
        entity.bookingId = charge.bookingId();
        entity.maintenanceTicketId = charge.maintenanceTicketId();
        entity.type = charge.type();
        entity.amount = charge.amount();
        entity.status = charge.status();
        entity.stripeReference = charge.stripeReference();
        entity.createdAt = charge.createdAt();
        return entity;
    }

    Charge toDomain() {
        return new Charge(id, bookingId, maintenanceTicketId, type, amount, status, stripeReference, createdAt);
    }
}
