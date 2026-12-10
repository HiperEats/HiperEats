package pt.ua.hipereats.domain.maintenance;

import java.time.Instant;
import java.util.Objects;

/**
 * A maintenance ticket of a scooter (BR8), opened when a use ends with low battery or after a fault
 * (HE-34). The technician (HE-202) and the closing (HE-203) come with their stories.
 *
 * @param id        null until the ticket is stored
 * @param faultCode the fault the scooter reported; null unless the reason is {@link TicketReason#FAULT}
 * @param dueAt     the SLA deadline (BR9)
 * @param bookingId the use that ended when the ticket was opened
 */
public record MaintenanceTicket(
        Long id,
        String scooterCode,
        TicketReason reason,
        String faultCode,
        TicketStatus status,
        Instant openedAt,
        Instant dueAt,
        Long bookingId) {

    public MaintenanceTicket {
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(openedAt, "openedAt");
        if ((reason == TicketReason.FAULT) != (faultCode != null)) {
            throw new IllegalArgumentException("A fault code is given only for a fault: " + reason + ", " + faultCode);
        }
    }

    // HE-200: stubs, the deadline is neither checked nor kept yet.

    /** An open ticket for a scooter whose use ended at or below the alert level. */
    public static MaintenanceTicket lowBattery(String scooterCode, Instant at, Instant dueAt, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.LOW_BATTERY, null, TicketStatus.OPEN, at, at, bookingId);
    }

    /** An open ticket for a scooter that reported a fault during its use. */
    public static MaintenanceTicket fault(
            String scooterCode, String faultCode, Instant at, Instant dueAt, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.FAULT, faultCode, TicketStatus.OPEN, at, at, bookingId);
    }

    public MaintenanceTicket withId(long newId) {
        return new MaintenanceTicket(newId, scooterCode, reason, faultCode, status, openedAt, openedAt, bookingId);
    }
}
