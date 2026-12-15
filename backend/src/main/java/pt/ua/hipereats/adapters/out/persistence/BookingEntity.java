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
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** A row of {@code bookings} (HE-32). */
@Entity
@Table(name = "bookings")
class BookingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "courier_id", nullable = false)
    private long courierId;

    @Column(name = "scooter_code", nullable = false)
    private String scooterCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Column(name = "delivery_address", nullable = false)
    private String deliveryAddress;

    @Column(name = "delivery_distance_km", nullable = false, precision = 6, scale = 2)
    private BigDecimal deliveryDistanceKm;

    @Column(name = "shift_id", nullable = false)
    private long shiftId;

    @Column(name = "reserved_at")
    private Instant reservedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "overtime_charge", precision = 8, scale = 2)
    private BigDecimal overtimeCharge;

    @Column(name = "fault_code")
    private String faultCode;

    @Column(name = "problem", length = 500)
    private String problem;

    @Column(name = "low_battery_at")
    private Instant lowBatteryAt;

    @Column(name = "reserved_until")
    private Instant reservedUntil;

    protected BookingEntity() {
        // for JPA
    }

    static BookingEntity from(Booking booking) {
        BookingEntity entity = new BookingEntity();
        entity.id = booking.id();
        entity.courierId = booking.courierId();
        entity.scooterCode = booking.scooterCode();
        entity.status = booking.status();
        entity.deliveryAddress = booking.deliveryAddress();
        entity.deliveryDistanceKm = booking.deliveryDistanceKm();
        entity.shiftId = booking.shiftId();
        entity.reservedAt = booking.reservedAt();
        entity.startedAt = booking.startedAt();
        entity.endedAt = booking.endedAt();
        entity.overtimeCharge = booking.overtimeCharge();
        entity.faultCode = booking.faultCode();
        entity.problem = booking.problem();
        entity.lowBatteryAt = booking.lowBatteryAt();
        entity.reservedUntil = booking.reservedUntil();
        return entity;
    }

    Booking toDomain() {
        return new Booking(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }
}
