package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketDamage;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** A row of {@code maintenance_tickets} (HE-34, BR8; the technician of HE-202). */
@Entity
@Table(name = "maintenance_tickets")
class MaintenanceTicketEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scooter_code", nullable = false)
    private String scooterCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketReason reason;

    @Column(name = "fault_code")
    private String faultCode;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "technician_id")
    private Long technicianId;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketDamage damage;

    protected MaintenanceTicketEntity() {
        // for JPA
    }

    static MaintenanceTicketEntity from(MaintenanceTicket ticket) {
        MaintenanceTicketEntity entity = new MaintenanceTicketEntity();
        entity.id = ticket.id();
        entity.scooterCode = ticket.scooterCode();
        entity.reason = ticket.reason();
        entity.faultCode = ticket.faultCode();
        entity.description = ticket.description();
        entity.status = ticket.status();
        entity.openedAt = ticket.openedAt();
        entity.dueAt = ticket.dueAt();
        entity.bookingId = ticket.bookingId();
        entity.technicianId = ticket.technicianId();
        entity.resolvedAt = ticket.resolvedAt();
        entity.damage = ticket.damage();
        return entity;
    }

    MaintenanceTicket toDomain() {
        return new MaintenanceTicket(
                id,
                scooterCode,
                reason,
                faultCode,
                description,
                status,
                openedAt,
                dueAt,
                bookingId,
                technicianId,
                resolvedAt,
                damage);
    }
}
