package pt.ua.hipereats.domain.maintenance;

import java.time.Instant;
import java.util.Objects;

/**
 * A maintenance ticket of a scooter (BR8), opened when a use ends with low battery or after a fault
 * (HE-34). An operator assigns it to a technician (HE-202). The SLA deadline (BR9) and the closing
 * (HE-203) come with their stories.
 *
 * @param id           null until the ticket is stored
 * @param faultCode    the fault the scooter reported; null unless the reason is {@link TicketReason#FAULT}
 * @param bookingId    the use that ended when the ticket was opened
 * @param technicianId the account of the technician the ticket is assigned to; null while it is open
 */
public record MaintenanceTicket(
        Long id,
        String scooterCode,
        TicketReason reason,
        String faultCode,
        TicketStatus status,
        Instant openedAt,
        Long bookingId,
        Long technicianId) {

    public MaintenanceTicket {
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(openedAt, "openedAt");
        if ((reason == TicketReason.FAULT) != (faultCode != null)) {
            throw new IllegalArgumentException("A fault code is given only for a fault: " + reason + ", " + faultCode);
        }
        if (status == TicketStatus.OPEN && technicianId != null) {
            throw new IllegalArgumentException("An open ticket has no technician: " + technicianId);
        }
        if (status == TicketStatus.ASSIGNED && technicianId == null) {
            throw new IllegalArgumentException("An assigned ticket needs a technician");
        }
    }

    /** An open ticket for a scooter whose use ended at or below the alert level. */
    public static MaintenanceTicket lowBattery(String scooterCode, Instant at, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.LOW_BATTERY, null, TicketStatus.OPEN, at, bookingId, null);
    }

    /** An open ticket for a scooter that reported a fault during its use. */
    public static MaintenanceTicket fault(String scooterCode, String faultCode, Instant at, long bookingId) {
        return new MaintenanceTicket(
                null, scooterCode, TicketReason.FAULT, faultCode, TicketStatus.OPEN, at, bookingId, null);
    }

    /**
     * The same ticket assigned to this technician (HE-202). An open ticket and an assigned one can be
     * assigned, also to another technician; a resolved one cannot.
     *
     * @throws TicketAlreadyResolvedException if the ticket is resolved
     */
    public MaintenanceTicket assignTo(long technician) {
        if (status == TicketStatus.RESOLVED) {
            throw new TicketAlreadyResolvedException(id);
        }
        return new MaintenanceTicket(
                id, scooterCode, reason, faultCode, TicketStatus.ASSIGNED, openedAt, bookingId, technician);
    }

    public MaintenanceTicket withId(long newId) {
        return new MaintenanceTicket(
                newId, scooterCode, reason, faultCode, status, openedAt, bookingId, technicianId);
    }
}
